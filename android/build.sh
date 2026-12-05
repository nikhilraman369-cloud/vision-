#!/bin/bash
# Builds LastRide.apk from ../index.html using the Android SDK on the build machine (no Gradle needed).
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
BT=$(ls -d "$SDK"/build-tools/* | grep -E "/[0-9]+\.[0-9]+\.[0-9]+$" | sort -V | tail -1)
PLAT=$(ls -d "$SDK"/platforms/android-* | grep -E "/android-[0-9]+$" | sort -V | tail -1)/android.jar
CODE="${VERSION_CODE:-1}"
echo "build-tools: $BT  platform: $PLAT  versionCode: $CODE"
rm -rf build && mkdir -p build/classes build/assets
cp ../index.html build/assets/index.html
cp ../intro.mp3 build/assets/intro.mp3
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$PLAT" --manifest AndroidManifest.xml -A build/assets -0 mp3 build/res.zip \
  --min-sdk-version 26 --target-sdk-version 34 --version-code "$CODE" --version-name "1.0.$CODE"
javac --release 8 -nowarn -classpath "$PLAT" -d build/classes $(find src -name '*.java')
"$BT/d8" --min-api 26 --lib "$PLAT" --output build $(find build/classes -name '*.class')
(cd build && zip -q base.apk classes.dex)
"$BT/zipalign" -f -p 4 build/base.apk build/aligned.apk
if [ -n "${KEYSTORE_B64:-}" ]; then
  echo "$KEYSTORE_B64" | base64 -d > build/key.jks
else
  echo "No signing key secret — using a temporary key (updates will need an uninstall)."
  keytool -genkeypair -keystore build/key.jks -storepass "${KEY_PASS:=forgekey}" -keypass "$KEY_PASS" -alias forge \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=FORGE" >/dev/null
fi
"$BT/apksigner" sign --ks build/key.jks --ks-pass "pass:${KEY_PASS:-forgekey}" --ks-key-alias forge --out ../LastRide.apk build/aligned.apk
"$BT/apksigner" verify ../LastRide.apk && ls -la ../LastRide.apk
