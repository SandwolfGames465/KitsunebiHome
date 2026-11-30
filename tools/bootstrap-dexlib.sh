#!/bin/sh
# Fetch dexlib2 2.5.2 and its runtime deps from Maven Central into tools/dexlib/, verifying pinned SHA256.
set -e
cd "$(dirname "$0")/.."
mkdir -p tools/dexlib
M=https://repo.maven.apache.org/maven2
while read -r sha path; do
  f=tools/dexlib/$(basename "$path")
  if [ -f "$f" ] && printf '%s  %s\n' "$sha" "$f" | sha256sum -c - >/dev/null 2>&1; then continue; fi
  curl --fail --location --retry 2 --output "$f" "$M/$path"
  printf '%s  %s\n' "$sha" "$f" | sha256sum -c -
done <<'EOF'
5a5c8982d8bd7d6e3bb1a0713049e3c78b719ec32b20f6b619885cec30a0dd61 org/smali/dexlib2/2.5.2/dexlib2-2.5.2.jar
4f580a9cff3ebb83cb3fd20bec88e37e4f183796ca652732992611620282daea org/smali/util/2.5.2/util-2.5.2.jar
a42edc9cab792e39fe39bb94f3fca655ed157ff87a8af78e1d6ba5b07c4a00ab com/google/guava/guava/31.1-jre/guava-31.1-jre.jar
766ad2a0783f2687962c8ad74ceecc38a28b9f72a2d085ee438b7813e928d0c7 com/google/code/findbugs/jsr305/3.0.2/jsr305-3.0.2.jar
a171ee4c734dd2da837e4b16be9df4661afab72a41adaf31eb84dfdaf936ca26 com/google/guava/failureaccess/1.0.1/failureaccess-1.0.1.jar
EOF
