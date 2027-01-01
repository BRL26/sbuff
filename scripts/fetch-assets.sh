#!/usr/bin/env bash
# Download the binary assets that sbuff bundles: the Alpine mini root filesystem, proot
# and proot's loader. They are not stored in git; the build workflows run this script
# before Gradle. Every download is checked against a pinned sha256.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ASSET="$ROOT/app/src/main/assets/alpine-minirootfs.tgz"
JNI="$ROOT/app/src/main/jniLibs/arm64-v8a"
PROOT="$JNI/libproot.so"
LOADER="$JNI/libproot-loader.so"

# Alpine 3.22 (apk-tools 2.x). Alpine 3.23+ ships apk-tools 3, which writes its database with
# O_TMPFILE + linkat(/proc/self/fd/N); proot does not support that, so apk add fails there.
ALPINE_URL="https://dl-cdn.alpinelinux.org/alpine/v3.22/releases/aarch64/alpine-minirootfs-3.22.8-aarch64.tar.gz"
ALPINE_SHA="36091efacd083c1cf5a8c837272530bff4fc72db1fbfdef559f52de0d890bca4"

# Portable static PRoot for Android arm64 (termux/proot fork, talloc statically linked).
PROOT_URL="https://skirsten.github.io/proot-portable-android-binaries/aarch64/proot"
PROOT_SHA="c902f35b3bce4013d2e78e3bf360b606523d55ab7b907578938577b243bfca38"
LOADER_SHA="19e707fa5035ffec8812ed189e32e49752af9cc478b64bde6d9155a680f36957"

check() {
  echo "$2  $1" | sha256sum -c -
}

mkdir -p "$(dirname "$ASSET")" "$JNI"

if [ ! -f "$ASSET" ]; then
  curl -fsSL --retry 3 -o "$ASSET.part" "$ALPINE_URL"
  mv "$ASSET.part" "$ASSET"
fi
check "$ASSET" "$ALPINE_SHA"

if [ ! -f "$PROOT" ]; then
  curl -fsSL --retry 3 -o "$PROOT.part" "$PROOT_URL"
  mv "$PROOT.part" "$PROOT"
fi
check "$PROOT" "$PROOT_SHA"
chmod +x "$PROOT"

# proot carries two loaders inside the binary: a 64-bit ELF at 792728..794624 and a 32-bit
# ELF right after it. The app ships the 64-bit one as libproot-loader.so in nativeLibraryDir,
# because Android only lets an app execute files from there.
python3 - "$PROOT" "$LOADER" <<'PY'
import sys

data = open(sys.argv[1], "rb").read()
offsets = []
i = 0
while True:
    i = data.find(b"\x7fELF", i)
    if i < 0:
        break
    offsets.append(i)
    i += 1
assert len(offsets) >= 3, offsets
open(sys.argv[2], "wb").write(data[offsets[1]:offsets[2]])
PY
check "$LOADER" "$LOADER_SHA"
chmod +x "$LOADER"

echo "sbuff binary assets are ready"
