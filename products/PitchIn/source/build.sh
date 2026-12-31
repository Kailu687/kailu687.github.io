#!/bin/bash
set -e
cd "$(dirname "$0")"
SDK=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf out && mkdir -p out/gen out/classes out/apk
rm -rf assets && mkdir assets && cp -r ../app/index.html ../app/ocr ../app/lib assets/
aapt package -f -m -0 wasm -0 gz -J out/gen -M AndroidManifest.xml -S res -A assets -I $SDK -F out/unsigned.apk
javac -nowarn --release 8 -classpath $SDK -d out/classes src/app/tripsplitter/*.java out/gen/app/tripsplitter/R.java 2>&1 | grep -v "warning" || true
dalvik-exchange --dex --output=out/apk/classes.dex out/classes
(cd out/apk && zip -q ../unsigned.apk classes.dex)
zipalign -f -p 4 out/unsigned.apk out/aligned.apk
[ -f release.keystore ] || keytool -genkeypair -keystore release.keystore -storepass tripsplit -keypass tripsplit -alias trip -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Trip splitter" 2>/dev/null
apksigner sign --ks release.keystore --ks-pass pass:tripsplit --key-pass pass:tripsplit --ks-key-alias trip --out out/trip-splitter.apk out/aligned.apk
apksigner verify -v out/trip-splitter.apk | head -5
ls -la out/trip-splitter.apk
