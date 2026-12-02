Independent own-process typed endpoint

BackendOperationEndpoint executes only BackendOperations.Request via ProcessBuilder with fixed enum-derived argv. Production start inherits the endpoint process identity and does not invoke su, ADB, Shizuku, a fallback shell, or an authorization request. This is a real local process transport, not a remote Binder/UserService transport and not proof of privileged device operations.

It must currently run in the app process: argv derives the app process UID's user. Before hosting in a privileged UserService, derive the target app user from a verified app identity, not the service's root/shell UID or caller-supplied user. IPC caller authentication, lifecycle/death handling, bounded wire decoder and Shizuku service hosting are next separate steps. Do not expose this class as an exported component.

One worker and zero task queue prevent overlap/unbounded replacement after a hung operation. The deadline covers worker dispatch, process creation, output reads and exit waiting. Production deadlines are the fixed request limits. Timeout/cancellation marks this endpoint closed, requests interruption, and schedules destroy on a separate single kill worker with zero queue so destroy cannot block the waiting caller. Neither interruption nor destroy is claimed as proof that a command/transaction stopped. A late process from a racing creation is destroyed without being accepted as completion. Close is cancellation, not durable operation cancellation evidence.

Captured combined stdout/stderr is read in fixed chunks into at most 65536 bytes. Oversized or failed reads produce unknown completion and invalidate the endpoint. Completed nonzero exit remains command failure. An absent process return is conservatively treated as possibly dispatched. The endpoint does not know the install/reboot journal and must not clear it.

Capabilities must be provided explicitly; no UID or identity READY path manufactures them. The production app currently has no caller of this endpoint and no operation-capability probe.

Focused tests include an actual /bin/sh child process only as a test factory (fixed printf command), bounded output, exit status, refusal, no capability dispatch, overlap, timeout despite a deliberately interruption-ignoring worker, and cancellation. Tests never run pm/appops/reboot or acquire root. Focused first pass: 9 tests, zero failures/errors. Further fresh focused/full/D8 results must be recorded before committing final source.

Final source accepted: fresh focused2 nine tests pass (/home/kit/backend-endpoint-focused2-xml-dec2 on android). Fresh full suite 32 classes, 431 tests, zero failures/errors, three existing skips, exit zero. Evidence /home/kit/backend-endpoint-full-xml-dec2 and /home/kit/backend-endpoint-full-summary-dec2.json on android. Production javac plus D8 --min-api 21 passed at /home/kit/backend-endpoint-proof-dec2/javac.log and d8.log. No IPC or physical device privilege claims.
