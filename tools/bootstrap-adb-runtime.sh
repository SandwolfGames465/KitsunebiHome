#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT HUP INT TERM
# Runtime JAR bucket shared by build.sh and full-production JVM harnesses.
while read -r hash name path; do
  dest=libs/androidx/jar/$name
  if [ ! -f "$dest" ]; then
    curl -fsSL --connect-timeout 10 --max-time 120 "https://repo.maven.apache.org/maven2/$path" -o "$work/$name"
    printf '%s  %s\n' "$hash" "$work/$name" | sha256sum -c -
    mkdir -p libs/androidx/jar; mv "$work/$name" "$dest"
  fi
  printf '%s  %s\n' "$hash" "$dest" | sha256sum -c -
done <<'DEPS'
14b6a8416f2ff4bfe6138b4a23ee39bc369fcdde088c6275c0d1944176201924 dadb-2.0.0.jar dev/mobile/dadb/2.0.0/dadb-2.0.0.jar
fe6fe91378f9bfa7b08c3864828ce418005cf28acca12e8847eb65c565c37500 okio-jvm-3.9.1.jar com/squareup/okio/okio-jvm/3.9.1/okio-jvm-3.9.1.jar
f9cdcdbff1f5de85380ae526977e683726c2aa42db1ed6e6e50ae89e496e95fd kotlin-stdlib-1.9.25.jar org/jetbrains/kotlin/kotlin-stdlib/1.9.25/kotlin-stdlib-1.9.25.jar
DEPS
