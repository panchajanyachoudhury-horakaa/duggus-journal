#!/usr/bin/env bash
# Publishes a Duggu's Journal update, the same way as the family's other apps:
# the release repo holds DuggusJournal.apk and version.json on main, and the app on his phone picks them up.
#
#   ./publish.sh /path/to/release-repo-checkout "What's new, in one line"
#
# Before running: raise versionCode and versionName in app/build.gradle.kts, and have
# release.jks + keystore.properties here (same key every time, or Android refuses the update).
# The public APK is built WITHOUT preset.properties, so no email address or PIN goes into the public repo.
set -euo pipefail
cd "$(dirname "$0")"
REPO="${1:?release repo checkout path}"; NOTES="${2:?one-line notes}"
[ -f keystore.properties ] || { echo "keystore.properties missing: restore the signing key first"; exit 1; }

code=$(sed -n 's/.*versionCode = \([0-9]*\).*/\1/p' app/build.gradle.kts)
name=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
if [ -f "$REPO/version.json" ]; then
  live=$(python3 -c 'import json,sys;print(json.load(open(sys.argv[1]))["versionCode"])' "$REPO/version.json")
  [ "$code" -gt "$live" ] || { echo "versionCode $code is not above the live $live: raise it first"; exit 1; }
fi

./gradlew -q :app:testDebugUnitTest
moved=""; if [ -f preset.properties ]; then mv preset.properties preset.properties.off; moved=1; fi
trap '[ -n "$moved" ] && mv preset.properties.off preset.properties' EXIT
./gradlew -q :app:assembleRelease
cp app/build/outputs/apk/release/app-release.apk "$REPO/DuggusJournal.apk"
if unzip -p "$REPO/DuggusJournal.apk" 'classes*.dex' | grep -aq '@gmail.com'; then echo "Personal email found in public APK: stopping"; exit 1; fi
python3 -c 'import json,sys;json.dump({"versionCode":int(sys.argv[1]),"versionName":sys.argv[2],"apk":"DuggusJournal.apk","notes":sys.argv[3]},open(sys.argv[4],"w"))' \
  "$code" "$name" "$NOTES" "$REPO/version.json"
git -C "$REPO" add DuggusJournal.apk version.json
git -C "$REPO" commit -q -m "Duggus Journal $name: $NOTES"
echo "Committed version $name in $REPO. Push it to publish."
