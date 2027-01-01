#!/bin/sh
# sbuff: run a command on the Android phone, as the app user (like Termux).
# Root is optional: "android su -c '<command>'" uses su when it is available.
PORT="${SBUFF_PORT:-47321}"
TOKEN="${SBUFF_TOKEN:-}"
if [ -z "$TOKEN" ] && [ -r /etc/sbuff/token ]; then
  TOKEN="$(cat /etc/sbuff/token)"
fi
if [ -z "$TOKEN" ]; then
  echo "sbuff: the Android bridge is off. Turn on the server in the sbuff app." >&2
  exit 127
fi
if [ "$#" -eq 0 ]; then
  echo "usage: android <command...>" >&2
  exit 2
fi
resp="$(mktemp /tmp/sbuff-android.XXXXXX)" || exit 1
{
  printf 'SBUFF/1\n%s\n%s\n' "$TOKEN" "$#"
  for a in "$@"; do
    printf '%s' "$a" | base64 | tr -d '\n'
    printf '\n'
  done
} | nc 127.0.0.1 "$PORT" > "$resp" 2>/dev/null
if [ ! -s "$resp" ]; then
  echo "sbuff: cannot reach the sbuff server on the phone (127.0.0.1:$PORT)." >&2
  echo "sbuff: turn on the server in the sbuff app and try again." >&2
  rm -f "$resp"
  exit 127
fi
hdr="$(head -n 1 "$resp")"
case "$hdr" in
  EXIT\ *)
    code="${hdr#EXIT }"
    tail -n +2 "$resp"
    rm -f "$resp"
    exit "${code:-0}"
    ;;
  *)
    cat "$resp"
    rm -f "$resp"
    exit 0
    ;;
esac
