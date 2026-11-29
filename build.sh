#!/bin/sh
set -e
cd /home/kit/KitsunebiHome
SDK=/home/kit/KitsunebiHome/sdk/android-36/android.jar
BT=/usr/lib/android-sdk/build-tools/debian
rm -rf out; mkdir -p out/cls out/dex out/gen
$BT/aapt2 compile --dir res -o out/res.zip
$BT/aapt2 link -o out/base.apk -I /home/kit/katlog/tools/android-8.0.0/android.jar --manifest AndroidManifest.xml --min-sdk-version 21 --target-sdk-version 36 -A assets out/res.zip --java out/gen
javac -source 8 -target 8 -cp $SDK -d out/cls $(find src out/gen -name '*.java')
java -cp /home/kit/katlog/tools/r8.jar com.android.tools.r8.D8 --min-api 21 --lib $SDK --output out/dex $(find out/cls -name '*.class')
cp out/base.apk out/u.apk; (cd out/dex && zip -q ../u.apk classes.dex)
$BT/zipalign -f 4 out/u.apk out/a.apk
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass:env KS_PASS -alias k -keypass:env KS_PASS -dname CN=Kitsunebi -keyalg RSA -keysize 2048 -validity 10000
apksigner sign --ks debug.keystore --ks-pass env:KS_PASS --out out/KitsunebiHome.apk out/a.apk
mkdir -p /files 2>/dev/null; cp out/KitsunebiHome.apk /files/KitsunebiHome.apk
