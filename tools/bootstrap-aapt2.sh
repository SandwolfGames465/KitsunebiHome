#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
version=8.10.1-12782657
sha=52f864b7fd20a9ff09fc3db96162537a63c5b38ecc1c2549db4b491c6a517ff0
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT HUP INT TERM
curl --fail --location --retry 2 --output "$work/aapt2.jar" "https://dl.google.com/dl/android/maven2/com/android/tools/build/aapt2/$version/aapt2-$version-linux.jar"
printf '%s  %s\n' "$sha" "$work/aapt2.jar" | sha256sum -c -
unzip -p "$work/aapt2.jar" aapt2 > "$work/aapt2"
chmod 755 "$work/aapt2"
"$work/aapt2" version
mv "$work/aapt2" tools/aapt2
unzip -p "$work/aapt2.jar" NOTICE > tools/aapt2-NOTICE
