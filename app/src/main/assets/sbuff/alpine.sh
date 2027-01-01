#!/bin/sh
# sbuff: run a command in this Alpine Linux environment.
# Used inside Alpine by the Freebuff CLI, and by the sbuff app through proot.
if [ "$#" -eq 0 ]; then
  exec /bin/sh
fi
if [ "$#" -eq 1 ]; then
  exec /bin/sh -c "$1"
fi
exec "$@"
