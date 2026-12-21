#!/usr/bin/env bash
# Publish an Ebb release through Supply Drop (everyone with Ebb 1.1.0+ sees it under Settings -> Updates).
#
#   ./publish_update.sh release/Ebb-1.2.0.apk "What changed" "Another change"
#
# Bump versionCode/versionName in app/build.gradle.kts first, build the unsigned release on CI (ci-out branch),
# then zipalign + sign with keystore/ebb-release.jks (the same key as always). Needs gws signed in to
# fyrefox.drew@gmail.com (the Drive that owns the files).
set -euo pipefail
cd "$(dirname "$0")"
APK=${1:?usage: ./publish_update.sh <apk> <note>...}; shift
ARGS=()
for n in "$@"; do ARGS+=(--note "$n"); done
exec supplydrop/publish.sh \
  --manifest 10Ks6DILYry1OJaCd-cVHEDjxKm1e2RKA \
  --folder 1ONqXm56-vULhlIqrp8ZTJyTxCoo7dksx \
  --signer bd342d281db22b14d58d4b9f3fb7510b5f75945ec38af32656e0d589431585f6 \
  --app Ebb --channel stable \
  --apk "$APK" "${ARGS[@]+"${ARGS[@]}"}"
