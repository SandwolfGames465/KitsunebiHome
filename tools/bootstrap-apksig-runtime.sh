#!/bin/sh
# Shared runtime jar bucket is used by build.sh AND full-source JVM test harnesses.
# Build vendored, audited sources locally. No network, signing, or fixture keys.
set -eu
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT HUP INT TERM
mkdir -p "$work/classes" libs/androidx/jar
javac -source 8 -target 8 -cp "${ANDROID_JAR:-sdk/android-36/android.jar}" -d "$work/classes" $(find third_party/apksig/com -name '*.java')
jar cf "$work/apksig.jar" -C "$work/classes" .
mv "$work/apksig.jar" libs/androidx/jar/apksig-9.5.3-api21.jar
