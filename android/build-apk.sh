#!/usr/bin/env bash
# Build and sign the Forever Home APK with the plain Android command-line tools (no Gradle), as the family car-care app does.
#   Ubuntu: sudo apt install aapt apksigner zipalign android-sdk-platform-23 dalvik-exchange
# Usage: KEYSTORE=path/to/foreverhome.jks KS_PASS=... ./build-apk.sh
# Keep the same keystore for every update: Android only installs an update signed with the same key.
set -euo pipefail
cd "$(dirname "$0")"
ANDROID_JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
: "${KEYSTORE:?set KEYSTORE to your .jks file}"; : "${KS_PASS:?set KS_PASS}"
KEY_ALIAS=${KEY_ALIAS:-foreverhome}
VERSION=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
grep -q '__ARTIFACT__' src/app/foreverhome/MainActivity.java && { echo "Set the artifact id in MainActivity.CLOUD first"; exit 1; }
rm -rf build assets && mkdir -p build/classes assets/www
cp ../web/app.html assets/www/index.html
cp ../web/claude-bar.js assets/claude-bar.js
aapt package -f -M AndroidManifest.xml -S res -A assets -I "$ANDROID_JAR" -F build/unsigned.apk
# stubs/: newer Android classes the app refers to (only called on phones that have them); compiled, never packaged
mkdir -p build/stubs && javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -Xlint:-options -d build/stubs $(find stubs -name '*.java')
javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -classpath build/stubs -Xlint:-options -encoding UTF-8 -d build/classes $(find src -name '*.java')
dalvik-exchange --dex --output=build/classes.dex build/classes
(cd build && aapt add -f unsigned.apk classes.dex >/dev/null)
zipalign -f -p 4 build/unsigned.apk build/aligned.apk
apksigner sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --v1-signing-enabled true --v2-signing-enabled true --out "build/forever-home-$VERSION.apk" build/aligned.apk
apksigner verify --print-certs "build/forever-home-$VERSION.apk" | head -3
rm -rf assets
echo "Built android/build/forever-home-$VERSION.apk"
