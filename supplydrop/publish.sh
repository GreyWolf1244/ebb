#!/usr/bin/env bash
# Supply Drop: publish a new release of an app to Google Drive.
#
#   supplydrop/publish.sh --manifest <manifestFileId> --folder <driveFolderId> --apk <path.apk> \
#       [--signer <sha256>] [--channel stable] [--min-version-code N] [--app "Name"] [--force] \
#       --note "first change" --note "second change"
#
# What it does:
#   1. reads package, versionCode, versionName from the APK (aapt2) and its signer SHA-256 (apksigner);
#      refuses if the signer isn't --signer, or the versionCode isn't higher than the published one (unless --force)
#   2. uploads the APK into the Drive folder and shares it "Anyone with the link: Viewer"
#   3. rewrites the manifest file IN PLACE (same file id, so every installed copy keeps finding it)
#   4. checks, without any login (like a friend's phone), that the manifest and the APK download and match
#
# Needs: gws (Google Workspace CLI) signed in to the Drive account that owns the files, curl, python3, java.
set -euo pipefail

T=${SUPPLYDROP_TOOLCHAIN:-/workspace/projects/3377bc82-0a88-4030-89bf-22970d94a6c4/work/toolchain}
AAPT2=${AAPT2:-$T/aarch64/aapt2}
APKSIGNER_JAR=${APKSIGNER_JAR:-$T/sdk/build-tools/34.0.0/lib/apksigner.jar}
JAVA=${JAVA:-$T/jdk17/bin/java}
[ -x "$JAVA" ] || JAVA=java

MANIFEST= FOLDER= APK= SIGNER= CHANNEL=stable MINVC=1 APP= FORCE=0
NOTES=()
while [ $# -gt 0 ]; do
  case "$1" in
    --manifest) MANIFEST=$2; shift 2;;
    --folder) FOLDER=$2; shift 2;;
    --apk) APK=$2; shift 2;;
    --signer) SIGNER=$(echo "$2" | tr 'A-F' 'a-f' | tr -d ': '); shift 2;;
    --channel) CHANNEL=$2; shift 2;;
    --min-version-code) MINVC=$2; shift 2;;
    --app) APP=$2; shift 2;;
    --note) NOTES+=("$2"); shift 2;;
    --force) FORCE=1; shift;;
    *) echo "unknown argument: $1" >&2; exit 2;;
  esac
done
[ -n "$MANIFEST" ] && [ -n "$APK" ] && [ -f "$APK" ] || { echo "usage: see the top of $0" >&2; exit 2; }

say() { printf '\n== %s\n' "$*"; }

say "Reading $APK"
BADGING=$("$AAPT2" dump badging "$APK" 2>/dev/null | grep -m1 "^package:" || true)
PKG=$(echo "$BADGING" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")
VC=$(echo "$BADGING" | sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p")
VN=$(echo "$BADGING" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p")
CERTS=$("$JAVA" -jar "$APKSIGNER_JAR" verify --print-certs "$APK")
APK_SIGNER=$(printf '%s\n' "$CERTS" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
if [ "$(printf '%s\n' "$CERTS" | grep -c '^Signer #[0-9]* certificate SHA-256')" != 1 ]; then echo "REFUSED: expected exactly one signer" >&2; exit 1; fi
SHA=$(sha256sum "$APK" | cut -d' ' -f1)
SIZE=$(stat -c %s "$APK")
echo "package $PKG  versionCode $VC  versionName $VN  size $SIZE"
echo "sha256  $SHA"
echo "signer  $APK_SIGNER"
[ -n "$PKG" ] && [ -n "$VC" ] && [ -n "$APK_SIGNER" ] || { echo "couldn't read the APK" >&2; exit 1; }
if [ -n "$SIGNER" ] && [ "$APK_SIGNER" != "$SIGNER" ]; then echo "REFUSED: signed with $APK_SIGNER, expected $SIGNER" >&2; exit 1; fi

say "Current manifest"
CUR=$(curl -sSL --max-time 60 "https://drive.google.com/uc?export=download&id=$MANIFEST")
echo "$CUR"
CURVC=$(printf '%s' "$CUR" | python3 -c 'import json,sys
try: print(int(json.load(sys.stdin).get("versionCode",0)))
except Exception: print(0)')
if [ "$VC" -le "$CURVC" ] && [ "$FORCE" != 1 ]; then echo "REFUSED: versionCode $VC is not newer than the published $CURVC (use --force to republish)" >&2; exit 1; fi

# gws only uploads files under the current directory, so the scratch dir lives here
TMP=$(mktemp -d "$PWD/.supplydrop.XXXXXX")
trap 'rm -rf "$TMP"' EXIT
PUBLISHED_AT=$(date -u +%Y-%m-%dT%H:%M:%SZ)

say "Uploading the APK"
NAME="$(basename "$APK")"
cp "$APK" "$TMP/$NAME"
META=$(python3 -c 'import json,sys; d={"name":sys.argv[1]}; 
if sys.argv[2]: d["parents"]=[sys.argv[2]]
print(json.dumps(d))' "$NAME" "$FOLDER")
UP=$(gws drive files create --json "$META" --upload "${TMP#$PWD/}/$NAME" --upload-content-type application/vnd.android.package-archive --params '{"fields":"id,webViewLink,size"}')
echo "$UP"
APKID=$(printf '%s' "$UP" | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
gws drive permissions create --params "{\"fileId\":\"$APKID\"}" --json '{"type":"anyone","role":"reader"}' >/dev/null
echo "shared: anyone with the link can download"

say "Updating the manifest in place"
python3 - "$TMP/manifest.json" "$PUBLISHED_AT" "$PKG" "$CHANNEL" "$VC" "$VN" "$APKID" "$SIZE" "$SHA" "$APK_SIGNER" "$MINVC" "$APP" "${NOTES[@]+"${NOTES[@]}"}" <<'PY'
import json, sys
out, published, pkg, ch, vc, vn, fid, size, sha, signer, minvc, app, *notes = sys.argv[1:]
m = {"schema": 1}
if app: m["app"] = app
m.update({"packageName": pkg, "channel": ch, "versionCode": int(vc), "versionName": vn, "apkFileId": fid,
          "apkSize": int(size), "sha256": sha, "signerSha256": signer, "notes": notes, "minVersionCode": int(minvc),
          "publishedAt": published})
open(out, "w").write(json.dumps(m, indent=1) + "\n")
print(json.dumps(m, indent=1))
PY
gws drive files update --params "{\"fileId\":\"$MANIFEST\"}" --upload "${TMP#$PWD/}/manifest.json" --upload-content-type application/json >/dev/null
gws drive permissions create --params "{\"fileId\":\"$MANIFEST\"}" --json '{"type":"anyone","role":"reader"}' >/dev/null || true

say "Checking like a stranger's phone (no login)"
sleep 3
ok=0
for i in 1 2 3 4 5; do
  curl -sSL --max-time 60 -o "$TMP/check.json" "https://drive.google.com/uc?export=download&id=$MANIFEST"
  if cmp -s "$TMP/check.json" "$TMP/manifest.json"; then ok=1; break; fi
  sleep 5
done
[ $ok = 1 ] && echo "manifest: OK (public, new content)" || { echo "manifest: the public copy doesn't match yet" >&2; exit 1; }
URL="https://drive.google.com/uc?export=download&id=$APKID"
curl -sSL --max-time 600 -D "$TMP/h1" -o "$TMP/dl.bin" "$URL"
if grep -qi '^content-type: text/html' "$TMP/h1"; then
  echo "Drive answered with its virus-scan page; following the confirm form"
  URL=$(python3 - "$TMP/dl.bin" <<'PY'
import re, sys, urllib.parse, html
s = open(sys.argv[1], encoding="utf-8", errors="replace").read()
f = re.search(r'<form[^>]*action="([^"]+)"[^>]*>(.*?)</form>', s, re.S)
params = re.findall(r'<input type="hidden" name="([^"]+)" value="([^"]*)"', f.group(2))
print(html.unescape(f.group(1)) + "?" + urllib.parse.urlencode(params))
PY
)
  curl -sSL --max-time 600 -o "$TMP/dl.bin" "$URL"
fi
GOT=$(sha256sum "$TMP/dl.bin" | cut -d' ' -f1); GOTSIZE=$(stat -c %s "$TMP/dl.bin")
[ "$GOT" = "$SHA" ] && echo "apk: OK ($GOTSIZE bytes, sha256 matches)" || { echo "apk: MISMATCH ($GOTSIZE bytes, $GOT)" >&2; exit 1; }

say "Published $PKG $VN ($VC)"
echo "APK file id   $APKID"
echo "APK link      https://drive.google.com/file/d/$APKID/view"
echo "Manifest id   $MANIFEST (unchanged)"
