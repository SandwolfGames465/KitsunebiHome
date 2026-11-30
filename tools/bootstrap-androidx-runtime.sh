#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
version=1.7.0
sha=0d4d007dc81277cd05502a2596044ed2cc55e41501dd1e7f6881200640dc12c0
classes_sha=23253da6395c256238f155ea02582d9f51fe8b92a4a1cc3965ff70a03e73a19c
aar=libs/androidx/aar/core-ktx-$version.aar
extracted=libs/androidx/x/core-ktx-$version
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT HUP INT TERM
if [ ! -f "$aar" ]; then
  curl --fail --location --retry 2 --output "$work/core-ktx.aar" "https://dl.google.com/dl/android/maven2/androidx/core/core-ktx/$version/core-ktx-$version.aar"
  printf '%s  %s\n' "$sha" "$work/core-ktx.aar" | sha256sum -c -
  mkdir -p libs/androidx/aar
  mv "$work/core-ktx.aar" "$aar"
fi
printf '%s  %s\n' "$sha" "$aar" | sha256sum -c -
if [ ! -f "$extracted/classes.jar" ]; then
  mkdir -p "$extracted"
  unzip -q "$aar" -d "$extracted"
fi
printf '%s  %s\n' "$classes_sha" "$extracted/classes.jar" | sha256sum -c -

# LiveData/Observer are runtime dependencies of libVLC DisplayManager.
version=2.3.1
sha=e55d38c372460f0a03997ddc950c67227511340fd74f8634d99d29653cd81ab1
classes_sha=602e02283d5135ee85ba6d2aeffba693bd10165deb8bdf709bb484f95a8f3082
aar=libs/androidx/aar/lifecycle-livedata-core-$version.aar
extracted=libs/androidx/x/lifecycle-livedata-core-$version
if [ ! -f "$aar" ]; then
  curl --fail --location --retry 2 --output "$work/livedata.aar" "https://dl.google.com/dl/android/maven2/androidx/lifecycle/lifecycle-livedata-core/$version/lifecycle-livedata-core-$version.aar"
  printf '%s  %s\n' "$sha" "$work/livedata.aar" | sha256sum -c -
  mkdir -p libs/androidx/aar
  mv "$work/livedata.aar" "$aar"
fi
printf '%s  %s\n' "$sha" "$aar" | sha256sum -c -
if [ ! -f "$extracted/classes.jar" ]; then
  mkdir -p "$extracted"
  unzip -q "$aar" -d "$extracted"
fi
printf '%s  %s\n' "$classes_sha" "$extracted/classes.jar" | sha256sum -c -

# DynamicAnimation Java API 1.1.0, API 21+, compiled against API 34.
# Append to tools/bootstrap-androidx-runtime.sh, after its mktemp/trap setup.
# Do not add the KTX artifact or a second copy of collection/core.
version=1.1.0
sha=9062cc6637136a49ad17f8603c72519052ff9a569e617fc1b6db7086304da88f
classes_sha=3a34abb1671045ea05bc6f7703c6a3ef183a64bb4da58fbde75378c87072ecf1
aar=libs/androidx/aar/dynamicanimation-$version.aar
extracted=libs/androidx/x/dynamicanimation-$version
if [ ! -f "$aar" ]; then
  curl --fail --location --retry 2 --output "$work/dynamicanimation.aar" "https://dl.google.com/dl/android/maven2/androidx/dynamicanimation/dynamicanimation/$version/dynamicanimation-$version.aar"
  printf '%s  %s\n' "$sha" "$work/dynamicanimation.aar" | sha256sum -c -
  mkdir -p libs/androidx/aar
  mv "$work/dynamicanimation.aar" "$aar"
fi
printf '%s  %s\n' "$sha" "$aar" | sha256sum -c -
if [ ! -f "$extracted/classes.jar" ]; then
  mkdir -p "$extracted"
  unzip -q "$aar" -d "$extracted"
fi
printf '%s  %s\n' "$classes_sha" "$extracted/classes.jar" | sha256sum -c -
printf '%s  %s\n' '3c110075b0e655adf5902d71e4b8f003d9b20b67e30ffc224b87e125709b2a15' "$extracted/AndroidManifest.xml" | sha256sum -c -
# The AAR has no resources but fix-androidx-r.py still needs its real manifest/R.txt.
