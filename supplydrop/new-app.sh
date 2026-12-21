#!/usr/bin/env bash
# Supply Drop: set up Drive hosting for a new app (or a new channel of one).
#
#   supplydrop/new-app.sh "Ripple" [channel]
#
# Creates the Drive folder "Supply Drop - <App>" (or "... <App> (<channel>)"), an empty manifest inside it
# (versionCode 0 = "no drop yet") shared "Anyone with the link: Viewer", and prints the two ids:
#   manifest file id -> SupplyDropConfig(manifestFileId = ...) in the app, and --manifest for publish.sh
#   folder id        -> --folder for publish.sh
# Needs gws signed in to the Drive account that will own the releases.
set -euo pipefail
APP=${1:?usage: new-app.sh "App name" [channel]}
CH=${2:-stable}
NAME="Supply Drop - $APP"; [ "$CH" != stable ] && NAME="$NAME ($CH)"
TMP=$(mktemp -d "$PWD/.supplydrop.XXXXXX")   # gws only uploads files under the current directory
trap 'rm -rf "$TMP"' EXIT
FOLDER=$(gws drive files create --json "{\"name\":\"$NAME\",\"mimeType\":\"application/vnd.google-apps.folder\"}" --params '{"fields":"id"}' \
  | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
printf '{"schema":1,"app":"%s","channel":"%s","versionCode":0,"versionName":"0","notes":[]}\n' "$APP" "$CH" > "$TMP/manifest.json"
MID=$(gws drive files create --json "{\"name\":\"supplydrop-manifest.json\",\"parents\":[\"$FOLDER\"]}" --upload "${TMP#$PWD/}/manifest.json" \
  --upload-content-type application/json --params '{"fields":"id"}' | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
gws drive permissions create --params "{\"fileId\":\"$MID\"}" --json '{"type":"anyone","role":"reader"}' >/dev/null
sleep 3
echo "public check: $(curl -sSL --max-time 60 "https://drive.google.com/uc?export=download&id=$MID")"
echo "folder id:        $FOLDER"
echo "manifest file id: $MID"
