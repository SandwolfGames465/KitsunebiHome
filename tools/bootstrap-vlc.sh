#!/bin/sh
# Fetch the official VideoLAN libVLC 3.6.0 AAR (Maven Central), verify its pinned SHA256,
# and extract classes.jar plus the arm64-v8a and armeabi-v7a native libraries into libs/.
set -e
cd "$(dirname "$0")/.."
sha=cd1855371bc0008e89ef7ec1fcb0042e740ee185d79408193f02d3824c88cb61
url=https://repo.maven.apache.org/maven2/org/videolan/android/libvlc-all/3.6.0/libvlc-all-3.6.0.aar
mkdir -p libs/jni
if [ -f libs/vlc.aar ] && printf '%s  %s\n' "$sha" libs/vlc.aar | sha256sum -c - >/dev/null 2>&1; then :; else
  curl --fail --location --retry 2 --output libs/vlc.aar "$url"
  printf '%s  %s\n' "$sha" libs/vlc.aar | sha256sum -c -
fi
unzip -o -q -j libs/vlc.aar classes.jar -d libs
for abi in arm64-v8a armeabi-v7a; do
  mkdir -p libs/jni/$abi
  unzip -o -q -j libs/vlc.aar "jni/$abi/*" -d libs/jni/$abi
done
