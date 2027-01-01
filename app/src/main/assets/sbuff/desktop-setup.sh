#!/bin/bash
# sbuff: install Freebuff Desktop (arm64) and the headless display tools in Ubuntu.
# First run only. Needs a network connection and about 1 GB of free space.
set -e
export DEBIAN_FRONTEND=noninteractive
APT="apt-get -o APT::Sandbox::User=root"
$APT update -qq
$APT install -y -qq --no-install-recommends \
  ca-certificates curl netcat-openbsd git \
  xvfb xauth xdotool fonts-dejavu-core \
  libgtk-3-0 libnotify4 libnss3 libxss1 libxtst6 xdg-utils libatspi2.0-0 libsecret-1-0 \
  libgbm1 libasound2t64 libcups2t64 libxkbcommon0 libxdamage1 libxrandr2 libxcomposite1 \
  libxfixes3 libdrm2 libatk-bridge2.0-0t64 libatk1.0-0t64 libpango-1.0-0 libcairo2 \
  libxshmfence1 libxrender1 libxext6 libxi6 libsm6 libice6 libnspr4 libx11-xcb1 libxcb-dri3-0
DEB=/tmp/freebuff-desktop.deb
rm -f "$DEB"
curl -fsSL --retry 3 -o "$DEB" "https://freebuff.com/api/desktop/download/linux-arm64"
dpkg -i "$DEB" || $APT -f install -y -qq --no-install-recommends
rm -f "$DEB"
ln -sf /bin/bash /bin/sh
test -x /opt/Freebuff/freebuff
echo "sbuff: Freebuff Desktop installed"
