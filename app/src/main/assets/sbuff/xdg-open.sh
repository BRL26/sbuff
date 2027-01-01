#!/bin/sh
# sbuff: catch the Freebuff Desktop sign-in link and pass it to the sbuff app.
# The app opens the link in the phone browser. The browser redirects back to
# 127.0.0.1 on this phone to finish sign-in.
case "$1" in
  http://127.0.0.1:*/auth/login/launch/*)
    printf '%s\n' "$1" > "${HOME:-/root}/.config/sbuff-signin-url"
    exit 0
    ;;
esac
if [ -x /usr/bin/xdg-open ]; then
  exec /usr/bin/xdg-open "$@"
fi
exit 0
