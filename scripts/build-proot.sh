#!/usr/bin/env bash
# Build PRoot and its loader for Android arm64-v8a and put them in jniLibs.
#
# PRoot comes from termux/proot (Android fork). Version 5.1.107.107 is used because it
# translates the statx(2) system call: Node.js 22 (and so npm) looks up files with statx,
# and older PRoot builds such as 5.1.0 pass the guest path untranslated, so node cannot
# find /usr/bin/npm. This build also links talloc statically, so libproot.so needs no
# extra shared libraries.
#
# Output:
#   app/src/main/jniLibs/arm64-v8a/libproot.so         (the proot executable, static)
#   app/src/main/jniLibs/arm64-v8a/libproot-loader.so  (proot loader, static)
#
# Needs the Android NDK: set ANDROID_NDK_HOME, or install NDK 27.3.13750724 under
# $ANDROID_HOME/ndk (the script can install it with sdkmanager when it is missing).
#
# The talloc build stands in for talloc's waf configure step (talloc-config.h) and adds
# the one lib/replace function bionic lacks (talloc-compat.c), as done by tessera-linux
# (scripts/proot/build.sh, GPL-3.0-or-later, Copyright (C) 2026 Daryan Kamaran Karim).
set -euo pipefail

PROOT_VERSION=5.1.107.107
PROOT_SHA256=ed0dbddc810ec2fab480c0f31b93aeba1623b7e7965a493245477bba9cec5696
TALLOC_VERSION=2.5.0
TALLOC_SHA256=912afa237510ae542a7733998eb18a12bcda35ab6729c8e2ddb43e8d0ebab007
NDK_VERSION=27.3.13750724
API=26
ABI=arm64-v8a
TARGET="aarch64-linux-android$API"

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
WORK="$ROOT/build/proot"
JNILIBS="$ROOT/app/src/main/jniLibs/$ABI"
JOBS="${JOBS:-$(getconf _NPROCESSORS_ONLN 2>/dev/null || echo 4)}"

sha256() { sha256sum "$1" | cut -d' ' -f1; }

find_ndk() {
  if [ -n "${ANDROID_NDK_HOME:-}" ] && [ -d "$ANDROID_NDK_HOME" ]; then
    echo "$ANDROID_NDK_HOME"
    return
  fi
  local sdk found=""
  for sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" /usr/local/lib/android/sdk "$HOME/Android/Sdk"; do
    [ -n "$sdk" ] && [ -d "$sdk/ndk" ] || continue
    for d in "$sdk"/ndk/*; do
      [ -x "$d/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" ] && found="$d"
    done
    if [ -z "$found" ] && [ -d "$sdk/ndk/$NDK_VERSION" ]; then
      found="$sdk/ndk/$NDK_VERSION"
    fi
    if [ -n "$found" ]; then
      echo "$found"
      return
    fi
    # No NDK yet: ask sdkmanager for one.
    local sm=""
    if command -v sdkmanager >/dev/null 2>&1; then
      sm="$(command -v sdkmanager)"
    elif [ -x "$sdk/cmdline-tools/latest/bin/sdkmanager" ]; then
      sm="$sdk/cmdline-tools/latest/bin/sdkmanager"
    fi
    if [ -n "$sm" ]; then
      echo "Installing Android NDK $NDK_VERSION with sdkmanager..." >&2
      yes | "$sm" --sdk_root="$sdk" "ndk;$NDK_VERSION" >&2 || true
      if [ -x "$sdk/ndk/$NDK_VERSION/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" ]; then
        echo "$sdk/ndk/$NDK_VERSION"
        return
      fi
    fi
  done
  return 1
}

NDK="$(find_ndk)" || {
  echo "Android NDK not found. Set ANDROID_NDK_HOME (for example to an unpacked NDK r27d)." >&2
  exit 1
}
echo "Using NDK: $NDK"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
CLANG="$BIN/clang"
AR="$BIN/llvm-ar"
NM="$BIN/llvm-nm"
STRIP="$BIN/llvm-strip"

fetch() { # url sha256 dest-dir
  local url=$1 sum=$2 dest=$3 file="$WORK/dl/$(basename "$1")"
  mkdir -p "$WORK/dl"
  [ -f "$file" ] || curl -fsSL "$url" -o "$file"
  [ "$(sha256 "$file")" = "$sum" ] || { echo "checksum mismatch for $file" >&2; rm -f "$file"; exit 1; }
  if [ ! -d "$dest" ]; then
    mkdir -p "$dest"
    tar -xzf "$file" -C "$dest" --strip-components=1
  fi
}

rm -rf "$WORK/src/proot" "$WORK/src/talloc"
fetch "https://github.com/termux/proot/archive/refs/tags/v$PROOT_VERSION.tar.gz" "$PROOT_SHA256" "$WORK/src/proot"
fetch "https://www.samba.org/ftp/talloc/talloc-$TALLOC_VERSION.tar.gz" "$TALLOC_SHA256" "$WORK/src/talloc"
P="$WORK/src/proot/src"
T="$WORK/src/talloc"

# Object list straight from the makefile, so upstream additions are picked up automatically.
OBJECTS=$(sed -n '/^OBJECTS += /,/^$/p' "$P/GNUmakefile" | grep -oE '[a-z0-9_/.-]+\.o')

arch_macro() { # target name
  "$CLANG" --target="$1" -E -dM -DNO_LIBC_HEADER "$P/arch.h" | awk -v n="$2" '$2 == n { print $3 }'
}

compile() { # target cflags... -- src obj
  local target=$1; shift
  local flags=()
  while [ "$1" != -- ]; do flags+=("$1"); shift; done
  shift
  mkdir -p "$(dirname "$2")"
  "$CLANG" --target="$target" "${flags[@]}" -c "$1" -o "$2"
}

B="$WORK/out/$ABI"
rm -rf "$B"; mkdir -p "$B/include"
echo "== $ABI ($TARGET)"

# talloc: one translation unit plus our config.h instead of waf.
cp "$HERE/proot/talloc-config.h" "$B/include/config.h"
compile "$TARGET" -O2 -D_GNU_SOURCE -D__STDC_WANT_LIB_EXT1__=1 -I"$B/include" -I"$T/lib/replace" -I"$T" -w \
  -- "$T/talloc.c" "$B/talloc/talloc.o"
compile "$TARGET" -O2 -- "$HERE/proot/talloc-compat.c" "$B/talloc/compat.o"
"$AR" rcs "$B/libtalloc.a" "$B/talloc/talloc.o" "$B/talloc/compat.o"

# build.h: version + the two feature probes the makefile runs.
{
  echo "#ifndef BUILD_H"
  echo "#define BUILD_H"
  echo "#undef VERSION"
  echo "#define VERSION \"$PROOT_VERSION\""
  for f in process_vm seccomp_filter; do
    if "$CLANG" --target="$TARGET" -D_GNU_SOURCE -I"$P" "$P/.check_$f.c" -o "$B/check_$f" >/dev/null 2>&1; then
      echo "#define HAVE_$(echo "$f" | tr a-z A-Z)"
    fi
  done
  echo "#endif"
} > "$B/include/build.h"

cflags=(
  -D_FILE_OFFSET_BITS=64 -D_GNU_SOURCE -I"$B/include" -I"$P" -I"$T"
  -DARG_MAX=131072
  # A few upstream files use string.h functions without including it.
  -include string.h
  # The loader ships next to libproot.so; Env.kt passes it via PROOT_LOADER.
  '-DPROOT_UNBUNDLE_LOADER="/proot-loader-not-set"'
  -O2 -Wall -Wno-unused-parameter -Wno-sign-compare
)
objs=() running=0
for o in $OBJECTS; do
  objs+=("$B/obj/$o")
  compile "$TARGET" "${cflags[@]}" -- "$P/${o%.o}.c" "$B/obj/$o" &
  running=$((running + 1))
  if [ "$running" -ge "$JOBS" ]; then wait -n || true; running=$((running - 1)); fi
done
wait || true
# clang deletes its output on failure, so a missing object means a failed compile.
for o in "${objs[@]}"; do [ -f "$o" ] || { echo "failed to compile ${o#"$B/obj/"}" >&2; exit 1; }; done

# Loader: static executable at PRoot's fixed loader address.
addr=$(arch_macro "$TARGET" LOADER_ADDRESS)
lf=(-D_FILE_OFFSET_BITS=64 -D_GNU_SOURCE -I"$P" -O2 -fPIC -ffreestanding $(arch_macro "$TARGET" LOADER_ARCH_CFLAGS))
mkdir -p "$B/loader-obj"
compile "$TARGET" "${lf[@]}" -- "$P/loader/loader.c" "$B/loader-obj/loader.o"
compile "$TARGET" "${lf[@]}" -- "$P/loader/assembly.S" "$B/loader-obj/assembly.o"
"$CLANG" --target="$TARGET" -static -nostdlib \
  -Wl,--build-id=none,-Ttext="$addr",--rosegment,-z,noexecstack,-z,max-page-size=16384 \
  -o "$B/loader" "$B/loader-obj/loader.o" "$B/loader-obj/assembly.o"

if [ "$(arch_macro "$TARGET" HAS_POKEDATA_WORKAROUND)" = true ]; then
  pw=$("$NM" "$B/loader" | awk '$3 == "pokedata_workaround" { print $1 }')
  st=$("$NM" "$B/loader" | awk '$3 == "_start" { print $1 }')
  printf '#include <unistd.h>\nconst ssize_t offset_to_pokedata_workaround=%d;\n' \
    $(( 16#$pw - 16#$st )) > "$B/loader-info.c"
  compile "$TARGET" "${cflags[@]}" -- "$B/loader-info.c" "$B/obj/loader/loader-info.o"
  objs+=("$B/obj/loader/loader-info.o")
fi

# Keep PT_TLS 64-byte aligned for Android arm64, and align segments to 16 KiB pages.
"$CLANG" --target="$TARGET" -c "$HERE/proot/tls-align.S" -o "$B/obj/sbuff-tls-align.o"
objs+=("$B/obj/sbuff-tls-align.o")
"$CLANG" --target="$TARGET" -static -o "$B/proot" "${objs[@]}" "$B/libtalloc.a" \
  -Wl,-z,noexecstack,-z,max-page-size=16384

mkdir -p "$JNILIBS"
"$STRIP" -o "$JNILIBS/libproot.so" "$B/proot"
"$STRIP" -o "$JNILIBS/libproot-loader.so" "$B/loader"
ls -l "$JNILIBS/libproot.so" "$JNILIBS/libproot-loader.so"
echo "proot $PROOT_VERSION is ready"
