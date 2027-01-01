#!/bin/sh
# sbuff: run a command in this Ubuntu Linux environment.
# Used inside Ubuntu by the Freebuff CLI, and by the sbuff app through proot.
if [ "$#" -eq 0 ]; then
  exec /bin/bash
fi
if [ "$#" -eq 1 ]; then
  exec /bin/bash -c "$1"
fi
exec "$@"
