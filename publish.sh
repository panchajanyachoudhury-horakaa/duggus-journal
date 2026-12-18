#!/usr/bin/env bash
# Publishes Duggu's Journal (his app) or Journal Master (the parents' app) to the release repo.
#
#   ./publish.sh <release-repo-checkout> kid "What's new"          # waits for a parent to tap Release in Journal Master
#   ./publish.sh <release-repo-checkout> kid "What's new" --now    # goes straight to his phone (first release only)
#   ./publish.sh <release-repo-checkout> master "What's new"       # Journal Master updates itself
#
# Before running: raise versionCode and versionName for that app in app/build.gradle.kts, and have
# release.jks + keystore.properties here (same key every time, or Android refuses the update).
# Neither APK contains family settings: those travel encrypted from Journal Master. The script refuses
# to publish an APK that contains an email address.
set -euo pipefail
cd "$(dirname "$0")"
REPO="${1:?release repo checkout path}"; APP="${2:?kid or master}"; NOTES="${3:?one-line notes}"; NOW="${4:-}"
[ -f keystore.properties ] || { echo "keystore.properties missing: restore the signing key first"; exit 1; }
case "$APP" in kid) Flavor=Kid ;; master) Flavor=Master ;; *) echo "Second argument must be kid or master"; exit 1 ;; esac

read -r code name < <(python3 - "$APP" <<'PY'
import re,sys
s=open('app/build.gradle.kts').read()
block=s[s.index('create("%s")' % sys.argv[1]):]; block=block[:block.index('}')]
print(re.search(r'versionCode = (\d+)',block).group(1), re.search(r'versionName = "(.*?)"',block).group(1))
PY
)
live_code() { [ -f "$1" ] && python3 -c 'import json,sys;print(json.load(open(sys.argv[1]))["versionCode"])' "$1" || echo 0; }
if [ "$APP" = kid ]; then
  for f in version.json pending.json; do
    [ "$code" -gt "$(live_code "$REPO/$f")" ] || { echo "versionCode $code is not above $f's: raise it first"; exit 1; }
  done
  apk="DuggusJournal-$name.apk"; json=$([ "$NOW" = "--now" ] && echo version.json || echo pending.json)
else
  [ "$code" -gt "$(live_code "$REPO/master.json")" ] || { echo "versionCode $code is not above the live master: raise it first"; exit 1; }
  apk="JournalMaster.apk"; json=master.json
fi

./gradlew -q ":app:test${Flavor}DebugUnitTest"
./gradlew -q ":app:assemble${Flavor}Release"
cp "app/build/outputs/apk/$APP/release/app-$APP-release.apk" "$REPO/$apk"
if unzip -p "$REPO/$apk" | grep -aqiE '[A-Za-z0-9._%+-]+@(gmail|googlemail|yahoo|outlook|hotmail|icloud)\.com'; then
  rm -f "$REPO/$apk"; echo "An email address was found in the APK: stopping"; exit 1
fi
python3 -c 'import json,sys;json.dump({"versionCode":int(sys.argv[1]),"versionName":sys.argv[2],"apk":sys.argv[3],"notes":sys.argv[4]},open(sys.argv[5],"w"))' \
  "$code" "$name" "$apk" "$NOTES" "$REPO/$json"
git -C "$REPO" add "$apk" "$json"
# Remove kid APKs that neither the live nor the waiting version points to.
keep=$(python3 -c 'import json,os,sys
for f in ("version.json","pending.json"):
    p=os.path.join(sys.argv[1],f)
    if os.path.exists(p): print(json.load(open(p))["apk"])' "$REPO")
for old in "$REPO"/DuggusJournal*.apk; do
  b=$(basename "$old"); echo "$keep" | grep -qx "$b" || git -C "$REPO" rm -q --ignore-unmatch "$b" || rm -f "$old"
done
git -C "$REPO" commit -q -m "$([ "$APP" = kid ] && echo "Duggu's Journal" || echo "Journal Master") $name: $NOTES"
echo "Committed $apk ($json) in $REPO. Push it to publish."
[ "$APP" = kid ] && [ "$json" = pending.json ] && echo "It reaches his phone once a parent taps Release in Journal Master."
exit 0
