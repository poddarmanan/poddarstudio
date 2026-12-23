#!/usr/bin/env bash
# ./release.sh 1.0.1 "what changed"  -> bumps the version, builds the signed app, checks it, fills repo/ (website + version.json + APK + source).
# Needs keys/ (kept on Manan's PC, never in the repo), JDK 21+, and the Android SDK in /opt/android.
set -euo pipefail
cd "$(dirname "$0")"; V=$1; NOTES=${2:-}; W=${WEB:-/home/claude/pkg/PoddarsStudio/dashboard}; REPO=${REPO:-/home/claude/poddarstudio}
export ANDROID_HOME=${ANDROID_HOME:-/opt/android}; BT=$(ls -d $ANDROID_HOME/build-tools/* | tail -1)
[ -f keys/keystore.properties ] || { echo "No signing key in keys/. A new key would break updates on phones: get the old one from the PC."; exit 3; }
CODE=$(python3 -c "a,b,c=map(int,'$V'.split('.'));print(a*10000+b*100+c)")
sed -i "s/const VER = '[0-9.]*'/const VER = '$V'/" $W/index.html
sed -i "s/versionCode [0-9]*/versionCode $CODE/; s/versionName \"[^\"]*\"/versionName \"$V\"/" mobile/android/app/build.gradle
FILES="index.html preact.js jsqr.js icon.png app.webmanifest fonts"
rm -rf mobile/www; mkdir -p mobile/www; for f in $FILES; do cp -r $W/$f mobile/www/; done
(cd mobile && npx cap sync android >/dev/null && echo "sdk.dir=$ANDROID_HOME" > android/local.properties && cd android && gradle -q --no-daemon assembleRelease)
APK=mobile/android/app/build/outputs/apk/release/app-release.apk
SIG=$($BT/apksigner verify --print-certs $APK | grep -m1 -o 'SHA-256 digest: .*' | cut -d' ' -f3)
[ -f cert.sha256 ] || echo $SIG > cert.sha256; [ "$SIG" = "$(cat cert.sha256)" ] || { echo "Signed with a different key, phones would refuse it."; exit 6; }
BADGE=$($BT/aapt dump badging $APK); grep <<<"$BADGE" "versionCode='$CODE' versionName='$V'"
mkdir -p $REPO/app; for f in $FILES sw.js; do rm -rf $REPO/$f; cp -r $W/$f $REPO/; done; touch $REPO/.nojekyll
cp $APK $REPO/poddars-studio.apk
V=$V CODE=$CODE NOTES=$NOTES python3 -c "import json,os;print(json.dumps(dict(v=os.environ['V'],code=int(os.environ['CODE']),notes=os.environ['NOTES'])))" > $REPO/version.json
rm -rf $REPO/app/mobile; tar -c --exclude=node_modules --exclude=www --exclude=build --exclude=.gradle --exclude=local.properties --exclude=assets/public mobile | tar -x -C $REPO/app; cp release.sh cert.sha256 $REPO/app/
if grep -rIlE "keystore.properties=|storePassword=[^\"]" $REPO --exclude=release.sh --exclude-dir=.git; then echo "a secret is in the repo folder"; exit 9; fi
[ -z "$(find $REPO -name '*.keystore' -o -name 'key.txt' -o -name keystore.properties)" ] || { echo "a key is in the repo folder"; exit 9; }
ls -la $REPO; echo "built $V ($CODE)"
