# APK trust verifier, first compiled slice

This is a cryptographic gate, not yet a downloader or installer. Nothing calls it
to install an APK. Remaining updater sources, package/version checks, private
staging, durable sessions, UI/scheduler and the reboot barrier are still queued.
No unfinished release is authorized by this slice.

## Policy

`ApkTrustVerifier.verify` takes the device API level and the **current** installed
APK content signers' DER certificates. Installer identity must be read from
PackageManager. Play (`com.android.vending`) is skipped unconditionally, before
opening the candidate. No override is exposed.

ApkVerifier's min/max checked platform version are both set to the device API.
This selects the platform's scheme and signer, including v3.1 SDK-targeted
rotation. A supported but broken v3/v3.1 signature cannot fall back to intact v2.
Success requires `isVerified()`, and the exact SHA-256 certificate **set** must
equal the installed current signer set. Signing history, old lineage members
and proof-of-rotation never authorize a different current certificate. Multiple
current signers must match completely, independent of ordering. Empty or invalid
signers, verification failures and runtime linkage failures fail closed.

V1-only is allowed on API21 to 23, rejected on API24+ as an explicit stricter
updater policy. This is not a claim that Android universally rejects legacy v1.

Callers must separately validate package name/version/minSdk and metadata
constraints. They must retain privately owned, unmodifiable candidate bytes and
feed the same verified bytes to the installer. A success verdict is NOT a token
that makes a mutable pathname safe. No such installation path is wired yet.

## Maintained dependency and fresh reference

Vendored complete apksig 9.5.3 sources, stable Google Maven version checked on
2026-11-30. Provenance, source archive hash and complete local compatibility diff
are in `third_party/apksig/PATCHES.txt` and `api21.patch`. This replaces 3.0.0's
v1/v2-only feasibility code, not modern support with a legacy fallback.

Fresh AOSP reference inspected before implementation:
https://android.googlesource.com/platform/tools/apksig/+/refs/heads/main/src/main/java/com/android/apksig/ApkVerifier.java

The builder documents verification of all requested SDK versions, and
`Result.getSignerCertificates()` picks the verified applicable scheme's content
signer rather than returning the signing lineage as an authorization set.

## Reproducible tests

First build production without publishing. Use your existing local signing
environment without placing its values in commands or source control:

```
PUBLISH_APK=0 sh build.sh
TRUST_APKSIGNER_JAR=/path/to/build-tools/36.0.0/lib/apksigner.jar python3 tests/apk_trust_test.py
```

The test requires build-tools 36+ for fixture signing. It creates ephemeral
TEST ONLY RSA keypairs in a temporary directory, never the TV's production key.
No test private keys enter the production APK, device or repository. Fixture
artifacts are retained locally at the printed temporary path for investigation.

For real API21 ART proof, boot an isolated API21 emulator first, then:

```
TRUST_APKSIGNER_JAR=/path/to/build-tools/36.0.0/lib/apksigner.jar \
TRUST_ADB_SERIAL=emulator-5580 ADB=/path/to/adb python3 tests/apk_trust_test.py
```

This checks ro.build.version.sdk=21, extracts the **actual production APK's DEX**,
adds only the test entrypoint DEX, pushes public fixture APKs/certificates into
its own temporary directory, runs `dalvikvm`, and removes that device directory
on success. It never installs an app or executes install/reboot commands.
The JVM-only Android Base64 facade is NOT placed in the device test DEX.

The vendored code is compiled into the existing shared runtime JAR bucket by
`tools/bootstrap-apksig-runtime.sh`, so full-production-source JVM harnesses
receive the same dependency without special per-test source-copy rules.

## Actual results, 2026-11-30

Production build passed, including unchanged strict DEX-reference tests (zero
unresolved class references and negative fixtures) and VLC resource tests.
113 assertions passed on JVM and on actual API21 x86_64 ART (Dalvik VM 2.1.0),
using the production DEX. This is not Robolectric or an R8 no-missing claim.

Fixtures cover v1, v1+v2, v1+v2+v3, v3.1 with rotated lineage, multiple current
signers, unsigned data, altered payload, altered v3 and v3.1 signature bytes
with v2 untouched. Tests verify the damaged modern signature passes the older
v2 platform check and fails the corresponding modern platform check, including
a requested SDK range. Device SDK selection is exercised for 21,23,24,27,28,32,
33,36. A v3.1 candidate using a different current key is rejected despite a
valid rotation lineage. Base64 adapter vectors test padded/unpadded decoding,
encoding and malformed input on both runtimes.

Modern SDK scheme checks here are implemented by apksig running on API21, not
an assertion that each of those Android versions was booted or installed on.
Fixture algorithms are RSA/SHA256. Other algorithms, hardware/provider variants
and real installer integration are not claimed tested by this slice.
