#!/usr/bin/env bash
# Build in the Hark sandbox (aarch64). Usage: ./build.sh [gradle tasks...]  (default: unit tests + release APK)
set -e
T=/workspace/projects/3377bc82-0a88-4030-89bf-22970d94a6c4/work/toolchain   # shared JDK17/SDK/Gradle (read-only)
source $T/env.sh
export GRADLE_RO_DEP_CACHE=$T/gradle-home/caches
export GRADLE_USER_HOME="$(cd "$(dirname "$0")" && pwd)/.gradle-home"
startproxy
cd "$(dirname "$0")"
trap 'pkill -f "[l]ocalproxy.py" || true' EXIT
gradle $AAPT2_OVERRIDE ${@:-:app:testReleaseUnitTest :app:assembleRelease} --console=plain
