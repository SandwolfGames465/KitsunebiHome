#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT HUP INT TERM
# Pinned upstream AARs; runtime JAR bucket is shared by build and JVM tests.
while read -r aar_sha jar_sha name url; do
  aar=libs/privileged/$name.aar
  jar=libs/androidx/jar/$name.jar
  if [ ! -f "$aar" ]; then
    curl -fsSL --connect-timeout 10 --max-time 120 "$url" -o "$work/dependency.aar"
    printf '%s  %s\n' "$aar_sha" "$work/dependency.aar" | sha256sum -c -
    mkdir -p libs/privileged
    mv "$work/dependency.aar" "$aar"
  fi
  printf '%s  %s\n' "$aar_sha" "$aar" | sha256sum -c -
  unzip -p "$aar" classes.jar > "$work/classes.jar"
  printf '%s  %s\n' "$jar_sha" "$work/classes.jar" | sha256sum -c -
  mkdir -p libs/androidx/jar
  cp "$work/classes.jar" "$jar"
done <<'DEPS'
a1ca5a8adb9ab11c42b71fc2d2a61b5a95cb4cdd06df0eb8c204c06813c2bb5b 58b5313bc19737346b6355972b92469a56aa5090ce9cfb7208af796bf456fb57 libsu-core-6.0.0 https://jitpack.io/com/github/topjohnwu/libsu/core/6.0.0/core-6.0.0.aar
33fe7191cdd69fcb66d649264f3b0c47acb2f3d6343afc05b98dbbff6f221963 584945c98f21b0c4e3ccdb74b51528f89852174c30bb2a4786c43a8ca456e496 shizuku-aidl-13.1.5 https://repo.maven.apache.org/maven2/dev/rikka/shizuku/aidl/13.1.5/aidl-13.1.5.aar
4659642c9339be0a26e9c65bb8648f7ad6d8f4a465f557993ccbc78802381635 8557b8c715d374f8da18e148ca5b971d1c7435e91447e6d4f7664403c7328760 shizuku-shared-13.1.5 https://repo.maven.apache.org/maven2/dev/rikka/shizuku/shared/13.1.5/shared-13.1.5.aar
4def9bde498ef8626614c2fc5db9af4749c86f16f6c33e3f5658d35e70bab59b 4315fcd853f487321548be5a997749fe43105fa29aaaa6f6e7a8cdc958a38357 shizuku-api-13.1.5 https://repo.maven.apache.org/maven2/dev/rikka/shizuku/api/13.1.5/api-13.1.5.aar
b0f18cd9812464ec171c53cac93a819fe411718a3965c311f01eb4de265381b3 35aee86b938cb8d06b315c9d73c30f41ec7cfdc10009a5de83733bc5c4db5051 shizuku-provider-13.1.5 https://repo.maven.apache.org/maven2/dev/rikka/shizuku/provider/13.1.5/provider-13.1.5.aar
DEPS
