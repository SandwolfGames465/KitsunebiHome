# Durable updater/countdown reservation

`UpdateRebootBarrier.forContext` is the single reservation store in credential
protected no-backup storage. Every operation takes a stable inode `FileLock`
using nonblocking tryLock, including reads. No JVM monitor can queue a UI
caller behind a worker. External contention or an overlapping in-process lock
returns unknown/busy immediately, never permission to proceed. All transitions persist with
`AtomicFile`, and explicitly fsync their content before finishing the write.
Neither an in-memory flag nor SharedPreferences is the install/reboot mutex.

Install callers reserve INSTALL before session creation, not merely commit.
They persist the returned session id before writing and committing. The engine
must release only on a confirmed terminal outcome. An exception during create,
lost output, absent/hidden session, disconnected client, or elapsed deadline
is not such an outcome. Persisted INSTALL remains busy across process death
and reboot until confirmed installed version/current signer reconciliation,
a confirmed terminal session outcome, or an explicit manual recovery action.
The recovery UI is a later integration slice; there is no automatic timeout.

The existing countdown now reserves COUNTDOWN before entering its foreground
service/countdown setup. A second process cannot reserve INSTALL during it.
Cancel/destroy before backend dispatch releases only its own token. Once a
backend may have dispatched, even cancellation, return, or client timeout
leaves the reservation busy. A late reboot command cannot race a new install.
A dead process's COUNTDOWN also remains busy for explicit recovery; a reboot
or process restart is deliberately not proof that an unknown command stopped.
Malformed/unknown schema, unavailable storage and failed reads fail closed.

This slice does not yet implement screen-lock diagnostics, delayed occurrence
retry, 2 AM update orchestration, manual recovery UI, or source/installer UI.
Nothing in these tests executes an installer or reboot command.

## Evidence

`python3 tests/update_barrier_test.py` tests actual production sources through
Robolectric on API21/28/34. It includes an actual *other host process* holding
the POSIX file lock, requiring reservation/read to return busy without waiting until that process releases
it, plus competing owners, journal reopening, backup recovery, malformed
journals, lost-create/no-session busy state, wrong tokens and mutual exclusion.
This is a host filesystem cross-process proof, not an Android hardware claim.

`python3 tests/reboot_runtime_test.py` uses the actual service on API28/34 and
fake reboot operations only. It covers reservation before countdown, blocked
installs throughout countdown, retained busy after possible dispatch, and
existing cancellation/permission/visibility behavior.

Journal reconciliation can release via `finishInstall(State expected)`, which compares the complete kind/token/backend/package/version/session snapshot while holding the same nonblocking OS lock. A snapshot taken before session recording cannot release the newer session state.

A static nonblocking ReentrantLock is acquired before opening the stable lock inode. Local contention, including same-thread recursion, fails closed without opening or closing another descriptor. This matters on POSIX platforms where closing any descriptor for an inode can drop another channel’s process-wide record lock. The gate is released only after the OS lock and its descriptor have closed. A multithreaded test holds both layers, exercises local competing callers, then probes the still-held OS lock from a real Python process.
