#!/bin/sh
# Pinned RE2/J and its declared runtime annotation dependency, shared by build and JVM harnesses.
# RE2/J hash independently matches the official GitHub release asset SHA256 and Maven bytes.
# https://api.github.com/repos/google/re2j/releases/tags/re2j-1.9
# JSpecify hash computed from the pinned Maven Central artifact, not an independent signature.
set -eu
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT HUP INT TERM
while read -r hash name path; do
  dest=libs/androidx/jar/$name
  if [ ! -f "$dest" ]; then
    curl -fsSL --proto '=https' --proto-redir '=https' --connect-timeout 10 --max-time 120 \
      "https://repo.maven.apache.org/maven2/$path" -o "$work/$name"
    printf '%s  %s\n' "$hash" "$work/$name" | sha256sum -c -
    mkdir -p libs/androidx/jar
    mv "$work/$name" "$dest"
  fi
  printf '%s  %s\n' "$hash" "$dest" | sha256sum -c -
done <<'DEPS'
9ec75b9e5997f2bcd2b522fa2be7e646bbc840265f0685fdc804d47773cac681 re2j-1.9.jar com/google/re2j/re2j/1.9/re2j-1.9.jar
070d75f261fe4c5b8202508366715f7f2d4660f88c8ef7e6d3575e48c9683b66 jspecify-1.0.1.jar org/jspecify/jspecify/1.0.1/jspecify-1.0.1.jar
DEPS
