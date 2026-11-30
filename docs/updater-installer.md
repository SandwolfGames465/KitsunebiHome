# Owned candidate and normal installer slice

UpdaterCandidate.verify reads installed current signing certificates (never history),
skips Play before reading download bytes, copies a bounded APK into app-private
storage, validates optional metadata hash/size, uses production ApkTrustVerifier,
checks actual package/newer version/minSdk, then retains one read-only FD and unlinks
the file. openStream is one-shot. No pathname approval escapes. The caller owns and
must close its download InputStream. The candidate owns its retained stream.

UpdaterInstaller uses UpdateRebootBarrier.forContext. Reservation precedes session
creation and session persistence precedes write. Creation/commit exceptions retain
busy. A confirmed synchronous abandonment before commit may release. Every write
rehashes and counts the same owned bytes before commit. Installed state is checked
before reservation and again before commit. App sessions request silent updating
only for self or installer-of-record; this is not a guarantee of silence.

Callbacks are explicit and private, with mutable PendingIntent on API31+. A random
reservation token is fixed in the callback data URI. Session, backend, action and
token must match durable state. Only known terminal statuses release the barrier.
Pending approval remains busy and attempts a notification to an allowlisted system
installer activity. Missing notification permission, unsupported OEM installer,
missing approval intent or an unavailable notification service cannot silently
approve or finish an install. No UI/runtime notification permission request is in
this slice. The later UI must surface busy/approval states honestly. Approval intents
are not persisted; after process death recovery consumes only authenticated terminal
proof, otherwise stays busy. Null session and elapsed
time are never interpreted as completion.

Tests use a fake installer backend exclusively and construct owned candidate FDs
with reflection for state-machine tests. Production cryptographic coverage remains
in apk_trust_test.py. These installer tests do not claim actual device installs.
Run python3 tests/updater_installer_test.py after the normal production build has
generated R.java. No install or reboot occurs in the tests.

Receiver work uses goAsync and one worker with a fixed four-element queue. Overflow
and stale queued work are dropped without altering install state. An eight-second
main-loop watchdog and the worker finally share an AtomicBoolean exactly-once
PendingResult completion gate; completion removes the watchdog callback. The
watchdog only completes broadcast ownership, never releases the install barrier.
An in-flight worker may still accept a valid terminal OS result after broadcast
ownership has expired. The watchdog cannot run while the main looper itself is
blocked by unrelated code.

Reconciliation never treats exact installed version/current signers as completion
proof, since an external installer could expose them before our session finishes.
It consumes only private authenticated terminal markers and releases through
whole-state compare-and-swap. A concurrent session/state change stays busy. Tests cover API21/28/34 fake
installer behavior, current signing info versus history, explicit mutable result
PendingIntent, nonce/session/malformed/replay rejection, approval activity system
allowlist, precommit installer/signer changes, abandonment failure, unknown
session refusal, engine lock contention and exactly-once broadcast completion. These additions require
the caller's serial test run; no extra device-install claims are implied.

Callbacks that start at least five seconds after receipt, or after their finish gate
expires, are discarded without touching durable state. Callback URI queries and
fragments are rejected as well as wrong nonce, backend, action or session. The
PendingIntent factory rejects non-explicit and selector-bearing callback intents.

The fake-backend suite also checks nonce/session/backend isolation, explicit
nonce-scoped PendingIntents (mutable on Android 31), decorated URI rejection,
current-signer set equality, fresh versus stale queued callbacks, watchdog timing,
and racing exactly-once finish. It does not claim a hardware broadcast timing test.

Install, recovery and terminal release share UpdaterInstaller.EngineGate. This is a
nonblocking static JVM tryLock acquired before opening a stable never-deleted
app-installer-engine.lock inode, then a nonblocking OS FileLock. Recursive calls are
rejected. The descriptor closes before JVM unlock, so a losing in-process contender
cannot open/close the inode and accidentally discard another thread's POSIX lock.
The gate spans candidate rechecks, create/write/commit/abandon and owned FD close.
No expiry clears ownership or durable busy state.

An authenticated known-terminal callback atomically creates an immutable empty
nonce/session/status proof marker and fsyncs it. Concurrent duplicates never rewrite
an AtomicFile. If engine ownership is unavailable, the callback accepts the proof
but does not release busy. After the backend has fully unwound, or on later recovery,
the gate owner can consume that exact session's proof and release the durable barrier.
A null session, matching installed APK, timeout or lost callback without proof always
stays busy. An old nonce's marker cannot complete a new reservation.
