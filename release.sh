#!/bin/bash
# Publishes the app that was just built, so that every installed Pip offers it. Raise versionCode and rewrite assets/news.json first.
set -euo pipefail
cd "$(dirname "$0")"; BT=$(ls -d ~/Android/Sdk/build-tools/* | tail -1); APK=android/app/build/outputs/apk/release/app-release.apk; URL=https://pip.arbos.workers.dev
KEY=e18fc412a40ea77776399d3a1312fec65826368d15ba8d81627d33e49e9a33f8   # phones refuse an update signed with any other key
"$BT/apksigner" verify --print-certs "$APK" | grep -q "$KEY" || { echo "signed with the wrong key"; exit 1; }
V=$(sed -n 's/^google.client=//p' android/local.properties); [ -n "$V" ] && unzip -p "$APK" 'classes*.dex' | grep -ac "$V" >/dev/null || { echo "the Google connection is missing from this build"; exit 1; }
read -r CODE NAME < <("$BT/aapt2" dump badging "$APK" | sed -nE "s/^package:.*versionCode='([0-9]+)' versionName='([^']+)'.*/\\1 \\2/p")
OLD=$(curl -fs "$URL/app.json" | python3 -c 'import json,sys; print(json.load(sys.stdin)["code"])' 2>/dev/null || echo 0)
[ "$CODE" -gt "$OLD" ] || { echo "version $CODE is not newer than the published $OLD"; exit 1; }
cp "$APK" relay/public/pip.apk; SHA=$(sha256sum "$APK" | cut -d' ' -f1)
python3 - "$CODE" "$NAME" "$SHA" <<'E'
import json, sys
json.dump({"code": int(sys.argv[1]), "name": sys.argv[2], "sha256": sys.argv[3], "news": json.load(open("android/app/src/main/assets/news.json"))}, open("relay/public/app.json", "w"))
E
bash "$PWD/halves.sh"   # stops here unless both computer halves are signed and match their mirrors
(cd relay && npx --yes wrangler deploy </dev/null | tail -4)
SERVED=(uv run -q --no-project --with 'cryptography>=43' python -I sign.py served)   # the signed statements and halves.json, exactly
for i in $(seq 12); do sleep 5; [ "$(curl -fs "$URL/pip.apk?v=$CODE" | sha256sum | cut -d' ' -f1)" = "$SHA" ] && curl -fs "$URL/app.json" | grep -q "$SHA" && "${SERVED[@]}" >/dev/null 2>&1 && { echo "published $NAME ($CODE) with both signed halves"; exit 0; }; done
echo "the server does not show the new version yet"; "${SERVED[@]}"; exit 1
