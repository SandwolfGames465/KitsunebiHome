dadb 2.0.0, mobile.dev inc., Apache License 2.0. Source and pinned API documentation
https://repo.maven.apache.org/maven2/dev/mobile/dadb/2.0.0/dadb-2.0.0-sources.jar
https://github.com/mobile-dev-inc/dadb
chub dadb search returned no documentation; reviewed published source JAR instead.
Uses explicit private key files, numeric IPv4 loopback only and bounded timeouts.
No discovery, pairing, TCP forwarding, default key path or remote device interfaces are used.
Okio JVM 3.9.1 (Apache2, Square) replaces the 2.10 transitive dependency (CVE-2023-3635).
Kotlin stdlib upgraded from 1.6.21 to 1.9.25 for dadb and Okio compatibility.
All three runtime JAR hashes are pinned in bootstrap-adb-runtime.sh and androidx-SHA256SUMS.
Runtime JARs share the historical libs/androidx/jar bucket so every existing actual-production
compile harness and signed-DEX verifier sees the exact same dependencies as build.sh.
Optional helper requires API26+ due to dadb key encoding using java.util.Base64.
