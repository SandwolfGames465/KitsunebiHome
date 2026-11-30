#!/bin/sh
# Fetch R8/D8 8.3.37 from Google Maven, verify pinned SHA256, place at tools/r8.jar (git-ignored).
set -e
cd "$(dirname "$0")/.."
sha=59753e70a74f918389cc87f1b7d66b5c0862932559167425708ded159e3de439
if [ -f tools/r8.jar ] && printf '%s  %s\n' "$sha" tools/r8.jar | sha256sum -c - >/dev/null 2>&1; then exit 0; fi
curl --fail --location --retry 2 --output tools/r8.jar https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.3.37/r8-8.3.37.jar
printf '%s  %s\n' "$sha" tools/r8.jar | sha256sum -c -
