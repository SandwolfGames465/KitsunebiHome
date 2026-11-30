# Kitsunebi Updater plan (draft, no code yet)

Status: plan only. Verified this session from docs: GitHub unauthenticated REST limit is 60 requests/hour per IP (docs.github.com rate-limits page); release JSON has draft/prerelease/immutable flags; PackageInstaller has STATUS_PENDING_USER_ACTION and requires a mutable PendingIntent receiver on target SDK 35+ (PackageInstaller reference, createSession/commit). NOT verified (fetch returned no text): exact setRequireUserAction / USER_ACTION_NOT_REQUIRED conditions and canRequestPackageInstalls semantics. Implementation must re-read those pages first and must not assume unattended install works for a non-privileged app.

## Sources
- Self: https://api.github.com/repos/SandwolfGames465/KitsunebiHome/releases/latest (already excludes draft and prerelease). Also accept F-Droid-style and direct URL sources per tracked app, each as an explicit user-entered entry. No HTML scraping.
- One conditional request (ETag/If-None-Match) per source per run; 304 does not count against primary limit. Back off on 403/429, honor Retry-After.
- Skip any package whose installer of record is Play (getInstallSourceInfo), by default.

## Selecting the APK
- Exactly one asset ending .apk, else refuse (ambiguity = no update). Download over HTTPS only, to app-private storage, size cap, resume not required.
- Before install, parse with PackageManager.getPackageArchiveInfo(GET_SIGNING_CERTIFICATES): package name equals tracked package, versionCode strictly greater than installed (long), signing cert SHA-256 set equals the installed app's signer (self: cbd1929f...ae35be pinned as expected). Tag name alone is never trusted. Mismatch = discard file, notify, never install.

## Install
- PackageInstaller session, STATUS_PENDING_USER_ACTION handled by posting a notification that launches the confirm intent. Silent path only when ADB loopback or root is opted in and a capability probe passes (typed fixed commands, e.g. pm install of the verified file, no arbitrary shell). Otherwise honest notification. Never claim silent when unavailable.
- Sessions recorded durably (session id, package, versionCode, file hash) so a restart reconciles via PackageInstaller.getSessionInfo / result broadcast, never by timeout.

## Schedule
- Daily around 2 AM local, WorkManager-style exact-enough job (or AlarmManager inexact window), network required, tolerant of missed runs (runs at next opportunity, once per day), DST/timezone safe by computing next local 02:00 each time.

## Interaction with reboot barrier
- Shares the single durable install/countdown reservation described in docs/reboot-update-barrier-plan.md. Updater takes INSTALL owner token before session commit and releases only on a confirmed final session result. Unknown = busy until reconciled. Reboot at 3 AM waits for it and for any screen wake lock (fail closed when unknown).

## Security
- No secrets in repo, no tokens needed for public repos. Pin cert, validate before every install, log no URLs with credentials, no cleartext HTTP, no redirects to non-HTTPS, delete downloaded APK after result.
- Tests: fake HTTP and fake installer; ambiguous assets, cert mismatch, lower version, wrong package, 304, 403/429 backoff, Play-installed skip, interrupted session recovery, no actual install or reboot.

## Open questions to resolve before coding
1. Exact unattended-update conditions on current Android (re-read docs).
2. Whether F-Droid index parsing is wanted in v1 or only GitHub plus direct URL.
