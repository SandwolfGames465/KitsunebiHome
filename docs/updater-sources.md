# Updater source adapters

These are isolated source adapters, not a wired updater, installer, UI or scheduler. A candidate is metadata only. The caller must apply the Play-installer skip before checking, download to private storage, perform ApkTrustVerifier cryptographic verification, require the same installed package and exact current signer set, and reject equal/lower versions before requesting any install reservation. No source metadata can bypass that gate.

## Source contracts

UpdaterSources.github takes an explicit owner/repository and an optional full-name RE2 asset regex. The pinned RE2/J 1.9 library preserves regular expressions without using Java backtracking on untrusted patterns. Backreferences and lookaround are unsupported and rejected with an explicit RE2 error before any request; there is no Java regex fallback. Patterns are limited to 256 UTF-16 units, release asset names to 512 units, and upstream RE2/J additionally bounds the compiled program. Version 1.9 includes upstream fixes for nested-counted-repeat compilation exhaustion and asymmetric Unicode folding nontermination. GET /repos/{owner}/{repo}/releases/latest is used, never a scraped HTML page. Drafts and prereleases are refused even if returned unexpectedly. Exactly one matching APK must exist; multiple compatible-looking variants are not guessed. Tags are display labels, never trusted version codes. Release asset size is enforced, and GitHub's optional SHA-256 digest is enforced when present.

Keep one GithubCache per exact source configuration, and one shared GithubBudget across ALL tracked GitHub sources. Persist every cache/budget field, even after exceptions, and serialize calls. The cache has an ETag plus the full candidate needed for 304, daily background deadline, 60-second per-entry manual-refresh throttle, last attempt, and retry deadline. The shared rolling budget allows at most 60 requests/hour and shares 403/429 backoff across entries. Failed attempts count. Retry-After seconds/HTTP dates and X-RateLimit-Reset extend the backoff. The 60-request ceiling is conservative because unauthenticated GitHub limits may also be consumed by other processes on the same public IP. Nothing retries in a loop.

UpdaterSources.direct accepts only an explicit HTTPS URL without URL credentials or fragments. Query strings are supported for download endpoints. It never scrapes, derives URLs, or guesses version/package from filenames. The actual APK supplies those facts after signature verification.

UpdaterSources.download creates a new private temporary APK, bounds the body to advertised size or 512 MiB (the same hard limit as the candidate/install layer), enforces any supplied digest, and deletes every partial/invalid file. The caller owns and must delete successful files. This does NOT make a verified path safe to pass later without a fresh trusted-stream integrity check; installers own that problem. The transport uses default platform TLS validation, explicit HTTPS-only redirects limited to five hops, 20-second connect/read timeouts, and a two-minute per-body deadline checked between reads. Call sources off the main thread; cancellation interrupts the streaming check. OS read calls can still consume their read timeout before cancellation is observed.

## F-Droid trust chain

UpdaterFdroidSource.Repository accepts a repository directory or its exact index-v2.json URL and a previously explicitly approved SHA-256 certificate fingerprint. Null/malformed pins are refused. Approval UI and persistence are the caller's responsibility; this adapter never learns/replaces a pin automatically.

Every check downloads entry.jar, verifies entry.json using the maintained Android java.util.jar.JarFile verifier with verification enabled, reads the signed payload to EOF before obtaining CodeSigner objects, requires exactly one signer, and compares the SHA-256 of its leaf certificate's DER bytes with the approved pin. Unsigned payloads, changed pins, extra payloads, duplicate/excessive JAR entries and bad signatures fail closed. The JAR download is capped at 1 MiB; declared expanded entries are also bounded. The official F-Droid Index-V2 specification recommends the standard Android/Java JAR verifier. The maintained F-Droid index library was inspected first but its JVM17/Kotlin/serialization dependency surface is not already bundled by this Java/API21 project, so the narrow built-in verifier is used instead of custom signature code.

The verified entry must describe index-v2.json with an exact positive size and SHA-256. The index body is bounded to 128 MiB, written to private storage, and verified before parsing. The parser streams past unrelated packages instead of materializing the entire official repository. repo.timestamp must match the signed entry timestamp. Caller supplies and persists the highest accepted timestamp per repository to reject rollback; timestamps over one day in the future also fail. There is no claim that this detects a frozen repository on first use, and no unsigned fallback.

Within the exact package, choose the highest stable version compatible with SDK and supported ABIs. Nonempty releaseChannels are prerelease and skipped. A tie between variants at the selected version is ambiguous and refused. Selected file size and SHA-256 come from the verified index and are enforced by the common APK downloader. Index file paths starting with / are relative to the repository DIRECTORY, not the HTTPS origin root. Traversal, alternate origins, percent escapes, query/fragment components and empty path segments are refused. This intentionally supports a strict subset of repository filenames.

Every temporary JAR/index is deleted on all outcomes. Android JAR signature algorithm support still follows the device security provider; unsupported signatures fail closed.

## Fresh documentation

Fetched and read on 2026-11-30 before implementation.

* GitHub REST latest release endpoint, asset size/digest, stable semantics and conditional requests: https://docs.github.com/en/rest/releases/releases
* GitHub official API documentation through Context Hub github/octokit; positive feedback submitted. F-Droid had no Context Hub entry, so official docs and source were used.
* F-Droid Index-V2 format and trust chain: https://gitlab.com/fdroid/wiki/-/wikis/Metadata/Index-V2
* F-Droid EntryVerifier fingerprint definition and optional upstream TOFU (not adopted here): https://fdroid.gitlab.io/fdroidclient/libs/index/--index--/org.fdroid.index.v2/-entry-verifier/-entry-verifier.html
* Android JarEntry, EOF-before-signers requirement and API1 availability: https://developer.android.com/reference/java/util/jar/JarEntry

## Tests and limits

Run serially with the production build and all other JVM work:

    python3 tests/updater_sources_test.py

This compiles only the production adapter sources against the existing Android-all runtime, uses fake HTTP, and generates real RSA/SHA-256 signed JAR fixtures with ephemeral TEST ONLY keys. Host tests cover GitHub selection, cache/ETag/throttle/rate budget, digest/size download failures, and the complete F-Droid signed-entry/index/APK integrity chain including wrong/unsigned/tampered/multiple signers, rollback, swapped index, bad metadata, compatibility and variant/path refusals. No production signing key is read, no app is installed, and no reboot is attempted.

Host JVM signature checks do not prove API21 ART's JarFile implementation or live network compatibility. Production strict DEX audit establishes referenced API availability, not Android cryptographic runtime correctness. Actual API21 signed-entry runtime coverage must be recorded separately before claiming it. No live repository network test is claimed by this suite.

Regex library research used the official https://github.com/google/re2j README and https://github.com/google/re2j/releases release notes, plus the public Pattern API source linked from that repository. The project has approximately 1,300 GitHub stars. Context Hub had no re2j documentation entry, so the primary documentation was read directly. Regression coverage includes nested-quantifier nonmatches, counted-repeat compilation limits, asymmetric Unicode case folding, unsupported syntax rejection, normal alternation and whole-name matching. Test JVM subprocesses have a wall-clock timeout so a regex regression cannot hang the harness indefinitely.

Dependency bootstrap is tools/bootstrap-re2j.sh. It downloads only pinned Maven Central artifacts into the existing shared runtime JAR bucket, verifies SHA-256 before atomic placement, and rechecks existing files rather than trusting their filenames. The RE2/J 1.9 digest independently matches the official GitHub release API asset digest and the Maven Central artifact bytes, 9ec75b9e5997f2bcd2b522fa2be7e646bbc840265f0685fdc804d47773cac681. Its POM declares JSpecify 1.0.1 as a runtime dependency; that small annotation JAR is pinned as well, with Maven artifact SHA-256 070d75f261fe4c5b8202508366715f7f2d4660f88c8ef7e6d3575e48c9683b66. The latter is artifact-byte integrity pinning, not an independently authenticated signature. RE2/J uses its upstream BSD-style Go license, and JSpecify uses Apache 2.0. Parent build integration must invoke the bootstrap before compiling production sources.
