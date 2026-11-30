#!/bin/sh
set -e
cd /home/kit/KitsunebiHome
SDK=/home/kit/KitsunebiHome/sdk/android-36/android.jar
BT=/usr/lib/android-sdk/build-tools/debian
rm -rf out; mkdir -p out/cls out/dex out/gen
$BT/aapt2 compile --dir res -o out/res.zip
AX=libs/androidx
AXPKGS=""; AXRES=""
for d in $AX/x/*; do
  if [ -d $d/res/values ]; then
    mkdir -p out/axres/$(basename $d)/values; grep -Ev "name=\"android:(lStar|fontVariationSettings|ttcIndex)\"" $d/res/values/values.xml > out/axres/$(basename $d)/values/values.xml
    $BT/aapt2 compile --dir out/axres/$(basename $d) -o out/ax-$(basename $d).zip
    AXRES="$AXRES out/ax-$(basename $d).zip"
  fi
  AXPKGS="$AXPKGS:$(sed -n 's/.*package="\([^"]*\)".*/\1/p' $d/AndroidManifest.xml | head -1)"
done
AXPKGS=${AXPKGS#:}
$BT/aapt2 link -o out/base.apk -I /home/kit/katlog/tools/android-8.0.0/android.jar --manifest AndroidManifest.xml --min-sdk-version 21 --target-sdk-version 36 --extra-packages $AXPKGS -A assets out/res.zip $AXRES --java out/gen
NDK=${ANDROID_NDK_HOME:-/home/kit/android-ndk-r25c}
LLVM=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
$LLVM/aarch64-linux-android21-clang -shared -fPIC -O2 -Wall -Wextra -Werror -Wl,-z,max-page-size=16384 -Wl,-z,defs -Wl,-soname,libkitsunebiplayer.so native/player_log.c -Llibs/jni/arm64-v8a -lvlc -llog -o libs/jni/arm64-v8a/libkitsunebiplayer.so
$LLVM/armv7a-linux-androideabi21-clang -shared -fPIC -O2 -Wall -Wextra -Werror -Wl,-z,max-page-size=16384 -Wl,-z,defs -Wl,-soname,libkitsunebiplayer.so native/player_log.c -Llibs/jni/armeabi-v7a -lvlc -llog -o libs/jni/armeabi-v7a/libkitsunebiplayer.so
VLC=libs/classes.jar
AXJARS=$(ls $AX/jar/*.jar $AX/x/*/classes.jar | tr '\n' ':')
javac -source 8 -target 8 -cp $SDK:$VLC:$AXJARS -d out/cls $(find src out/gen -name '*.java')
java -cp /home/kit/katlog/tools/r8.jar com.android.tools.r8.D8 --min-api 21 --lib $SDK --output out/dex $(find out/cls -name '*.class') $VLC $(ls $AX/jar/*.jar $AX/x/*/classes.jar)
cp out/base.apk out/u.apk; (cd out/dex && zip -q ../u.apk classes*.dex)
mkdir -p out/lib/lib; rm -rf out/lib/lib/*; mkdir -p out/lib/lib/arm64-v8a out/lib/lib/armeabi-v7a; cp libs/jni/arm64-v8a/*.so out/lib/lib/arm64-v8a/; cp libs/jni/armeabi-v7a/*.so out/lib/lib/armeabi-v7a/; (cd out/lib && zip -0 -qr ../u.apk lib)
$BT/zipalign -p -f 4 out/u.apk out/a.apk
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass:env KS_PASS -alias k -keypass:env KS_PASS -dname CN=Kitsunebi -keyalg RSA -keysize 2048 -validity 10000
apksigner sign --ks debug.keystore --ks-pass env:KS_PASS --out out/KitsunebiHome.apk out/a.apk
mkdir -p /files 2>/dev/null; cp out/KitsunebiHome.apk /files/KitsunebiHome.apk
