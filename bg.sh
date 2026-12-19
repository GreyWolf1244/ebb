#!/usr/bin/env bash
# run ./build.sh in the background; log -> build.log
cd "$(dirname "$0")"
rm -f build.log
nohup setsid ./build.sh "$@" > build.log 2>&1 < /dev/null & disown
