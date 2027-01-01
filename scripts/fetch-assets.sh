#!/usr/bin/env bash
# Download the Ubuntu base root filesystem that sbuff bundles. It is not stored in git;
# the build workflows run this script before Gradle. The download is checked against a
# pinned sha256. PRoot is built from source by scripts/build-proot.sh.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ASSET="$ROOT/app/src/main/assets/rootfs.tgz"

# Ubuntu 24.04 LTS (glibc). Freebuff ships a glibc-linked arm64 binary, so the userland must
# be glibc (Alpine's musl loader cannot start it).
UBUNTU_URL="https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.5-base-arm64.tar.gz"
UBUNTU_SHA="a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2"

mkdir -p "$(dirname "$ASSET")"

if [ ! -f "$ASSET" ]; then
  curl -fsSL --retry 3 -o "$ASSET.part" "$UBUNTU_URL"
  mv "$ASSET.part" "$ASSET"
fi
echo "$UBUNTU_SHA  $ASSET" | sha256sum -c -

echo "sbuff Ubuntu root filesystem is ready"
