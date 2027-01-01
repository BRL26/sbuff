#!/usr/bin/env bash
# Download the Alpine mini root filesystem that sbuff bundles. It is not stored in git;
# the build workflows run this script before Gradle. The download is checked against a
# pinned sha256. PRoot is built from source by scripts/build-proot.sh.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ASSET="$ROOT/app/src/main/assets/alpine-minirootfs.tgz"

# Alpine 3.22 (apk-tools 2.x). Alpine 3.23+ ships apk-tools 3, which writes its database with
# O_TMPFILE + linkat(/proc/self/fd/N); proot does not support that, so apk add fails there.
ALPINE_URL="https://dl-cdn.alpinelinux.org/alpine/v3.22/releases/aarch64/alpine-minirootfs-3.22.8-aarch64.tar.gz"
ALPINE_SHA="36091efacd083c1cf5a8c837272530bff4fc72db1fbfdef559f52de0d890bca4"

mkdir -p "$(dirname "$ASSET")"

if [ ! -f "$ASSET" ]; then
  curl -fsSL --retry 3 -o "$ASSET.part" "$ALPINE_URL"
  mv "$ASSET.part" "$ASSET"
fi
echo "$ALPINE_SHA  $ASSET" | sha256sum -c -

echo "sbuff Alpine root filesystem is ready"
