Verified own-app target binding slice

BackendOperationTarget is constructed only locally from a trusted service/app Context, never decoded from IPC. The Context package and ApplicationInfo package must equal the compile-time own package. Its UID must match PackageManager's installed ApplicationInfo. System/shared, isolated and sandbox IDs are refused; ordinary app IDs 10000 through 19999 only, failing closed outside that range.

The execution identity is independently checked: own process must match the verified app UID; explicit root host must execute as UID 0; Shizuku service host must execute as UID 0 or 2000. This is identity evidence only. It neither starts/probes a provider nor grants any operation capability, and must not be used to authorize one.

Grant/app-op user arguments derive only from verified appUid/100000, not the root/shell service process UID. No caller-selected package, UID, user or command text exists. This fixes the prerequisite for a future multi-user privileged service without assuming such a service Context is available/valid on every device.

The typed endpoint's verified-target constructor pins that exact immutable object. A verified-target Binder accepts only the identical object used by its endpoint, checks the original execution UID has not changed, and authenticates callers against the verified application UID (not root/shell). It does not accept a caller of UID 0 merely because the service executes as root. Command construction and endpoint entry recheck execution identity. The default own-process production endpoint now refuses root/shell and all nonordinary app execution identities rather than deriving a user implicitly there.

No service is registered/exported/started by this slice. There is no authorization UI, Shizuku UserService, libsu service, setup migration or existing caller wiring yet. Provider-specific service Context behavior still needs integration and physical validation. Existing API21 guards and no-Sui policy remain untouched.

Focused2 evidence on android: /home/kit/backend-target-focused2-xml-dec2, 16 tests, zero failures/errors. Includes work-profile target arithmetic, host/target mismatch, changed execution identity, exact target binding and Binder caller UID checks. Tests use Robolectric's simulated process/caller UIDs; no real root or cross-process privilege test is claimed. Full suite and production compile/min-API21 D8 are acceptance gates.

Accepted checkpoint: full suite exit zero, 35 classes, 468 tests, zero failures/errors and three existing skips. XML and summary under /home/kit/backend-target-full-xml-dec2 and /home/kit/backend-target-full-summary-dec2.json on android. Production javac and min-API21 D8 passed under /home/kit/backend-target-proof-dec2. No physical privilege validation.
