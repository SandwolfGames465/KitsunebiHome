#!/bin/sh
set -e
cd "$(dirname "$0")"
SDK=${ANDROID_JAR:-$PWD/sdk/android-36/android.jar}
BT=${BUILD_TOOLS:-/usr/lib/android-sdk/build-tools/debian}
R8_JAR=${R8_JAR:-$PWD/tools/r8.jar}
export ANDROID_JAR=$SDK R8_JAR
AAPT2=${AAPT2:-./tools/aapt2}
[ -x "$AAPT2" ] || sh tools/bootstrap-aapt2.sh
sh tools/bootstrap-androidx-runtime.sh
sh tools/bootstrap-vlc.sh
sh tools/bootstrap-r8.sh
sh tools/bootstrap-dexlib.sh
sh tools/bootstrap-adb-runtime.sh
sh tools/bootstrap-privileged-runtime.sh
sh tools/bootstrap-apksig-runtime.sh
sh tools/bootstrap-re2j.sh
python3 tools/verify-audio-normalization.py
rm -rf out; mkdir -p out/cls out/dex out/gen
$AAPT2 compile --dir res -o out/res.zip
PERF_NATIVE=
PERF_RES=
PERF_SRC=src-prod
cp AndroidManifest.xml out/AndroidManifest.xml
if [ "${PERFORMANCE_REPORT_TEST:-0}" = 1 ]; then
  mkdir -p out/performance-test-res/values
  cat > out/performance-test-res/values/performance_report_test.xml <<'EOF'
<resources><string name="performance_report_test_endpoint" translatable="false">https://punctually-lastly-preeminent-armadillo.kitten.space/</string></resources>
EOF
  $AAPT2 compile --dir out/performance-test-res -o out/performance-test-res.zip
  PERF_NATIVE=-DFULL_VLC_TEST
  PERF_SRC=src-temp
  python3 -c "import sys;m=open('AndroidManifest.xml').read();a=open('src-temp/manifest-additions.xml').read();open('out/AndroidManifest.xml','w').write(m.replace('</application>',a+'</application>'))"
  PERF_RES=out/performance-test-res.zip
fi
# libVLC includes helper views whose bytecode references org.videolan.R.
unzip -q libs/vlc.aar 'res/*' -d out/vlc
$AAPT2 compile --dir out/vlc/res -o out/vlc-res.zip
AX=libs/androidx
AXPKGS=""; AXRES=""
for d in $AX/x/*; do
  if [ -d $d/res/values ]; then
    $AAPT2 compile --dir "$d/res" -o out/ax-$(basename $d).zip
    AXRES="$AXRES out/ax-$(basename $d).zip"
  fi
  AXPKGS="$AXPKGS:$(sed -n 's/.*package="\([^"]*\)".*/\1/p' $d/AndroidManifest.xml | head -1)"
done
AXPKGS=${AXPKGS#:}:org.videolan
$AAPT2 link -o out/base.apk -I "$SDK" --manifest out/AndroidManifest.xml --min-sdk-version 21 --target-sdk-version 36 --extra-packages $AXPKGS -A assets out/res.zip out/vlc-res.zip $AXRES $PERF_RES --java out/gen
python3 tools/fix-androidx-r.py out/gen
NDK=${ANDROID_NDK_HOME:-/home/kit/android-ndk-r25c}
LLVM=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
$LLVM/aarch64-linux-android21-clang -shared -fPIC -O2 -Wall -Wextra -Werror -Wl,-z,max-page-size=16384 -Wl,-z,defs -Wl,-soname,libkitsunebiplayer.so $PERF_NATIVE native/player_log.c -Llibs/jni/arm64-v8a -lvlc -llog -o libs/jni/arm64-v8a/libkitsunebiplayer.so
$LLVM/armv7a-linux-androideabi21-clang -shared -fPIC -O2 -Wall -Wextra -Werror -Wl,-z,max-page-size=16384 -Wl,-z,defs -Wl,-soname,libkitsunebiplayer.so $PERF_NATIVE native/player_log.c -Llibs/jni/armeabi-v7a -lvlc -llog -o libs/jni/armeabi-v7a/libkitsunebiplayer.so
VLC=libs/classes.jar
AXJARS=$(ls $AX/jar/*.jar $AX/x/*/classes.jar | tr '\n' ':')
javac -source 8 -target 8 -cp $SDK:$VLC:$AXJARS -d out/cls $(find src $PERF_SRC out/gen -name '*.java')
java -cp "$R8_JAR" com.android.tools.r8.D8 --min-api 21 --lib $SDK --output out/dex $(find out/cls -name '*.class') $VLC $(ls $AX/jar/*.jar $AX/x/*/classes.jar)
cp out/base.apk out/u.apk; (cd out/dex && zip -q ../u.apk classes*.dex)
mkdir -p out/lib/lib; rm -rf out/lib/lib/*; mkdir -p out/lib/lib/arm64-v8a out/lib/lib/armeabi-v7a; cp libs/jni/arm64-v8a/*.so out/lib/lib/arm64-v8a/; cp libs/jni/armeabi-v7a/*.so out/lib/lib/armeabi-v7a/; (cd out/lib && zip -0 -qr ../u.apk lib)
$BT/zipalign -p -f 4 out/u.apk out/a.apk
# Signing: KS_FILE, KS_ALIAS and KS_PASS must be set in the environment (see README). No fallback.
: "${KS_FILE:?set KS_FILE}" "${KS_ALIAS:?set KS_ALIAS}" "${KS_PASS:?set KS_PASS}"
[ -f "$KS_FILE" ] || { echo "keystore not found" >&2; exit 1; }
KEY_PASS=${KEY_PASS:-$KS_PASS}
export KS_PASS KEY_PASS
apksigner sign --ks "$KS_FILE" --ks-key-alias "$KS_ALIAS" --ks-pass env:KS_PASS --key-pass env:KEY_PASS --out out/KitsunebiHome.apk out/a.apk
# Audit the actual signed DEX before any delivery path is updated.
python3 tests/dex_reference_test.py
python3 tests/vlc_resources_test.py
if [ "${PUBLISH_APK:-1}" = 1 ]; then
  mkdir -p /files 2>/dev/null; cp out/KitsunebiHome.apk /files/KitsunebiHome.apk
fi
