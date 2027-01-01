#!/bin/bash
# sbuff: run Freebuff Desktop headless in Xvfb (experimental host for the normal Freebuff app).
# xvfb-run starts this script with DISPLAY and XAUTHORITY set, so xdotool can click the
# "Continue in browser" button on the sign-in screen. The xdg-open helper saves that
# sign-in link, and the sbuff app opens it in the phone browser.
export HOME="${HOME:-/root}"
export XDG_CONFIG_HOME="$HOME/.config"
export XDG_RUNTIME_DIR="/tmp/sbuff-runtime"
mkdir -p "$XDG_CONFIG_HOME" "$XDG_RUNTIME_DIR"
chmod 700 "$XDG_RUNTIME_DIR" 2>/dev/null || true

STATE="$HOME/.config/freebuff-desktop/state.json.auth-secrets.json"
URLFILE="$HOME/.config/sbuff-signin-url"
rm -f "$URLFILE"

# When signed out, click "Continue in browser" (center of the 1280x800 splash screen)
# until the sign-in link is saved or the app is signed in.
if [ ! -s "$STATE" ]; then
  (
    for i in $(seq 1 90); do
      sleep 2
      if [ -s "$STATE" ] || [ -s "$URLFILE" ]; then
        exit 0
      fi
      xdotool mousemove 640 450 click 1 >/dev/null 2>&1 || true
    done
  ) &
fi

exec /opt/Freebuff/freebuff --no-sandbox --disable-gpu --disable-dev-shm-usage "$@"
