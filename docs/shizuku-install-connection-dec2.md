Authorized install connection

API21-loadable shim returns unavailable below API24 without accessing a provider or Context. Binding is worker-only, requires Normal-mode Shizuku provider eligibility and existing explicit Shizuku authorization. It does not ask for authorization. A separate install UserService tag/process lifetime isolates grant/reboot connection cleanup. Connection readiness has a bounded wait; there is no retry/rebind or alternative privilege-provider selection. The pinned client is closed on disconnection and teardown.

Production javac and D8 min API21 passed. Exact-tree permission-batch-full-dde403c7-1bbf-4bbc-9fd0-8a48fb37aca0 validated 50 expected classes, 573 tests, zero failures/errors and three skips, matching source hashes and exit receipt. Updater caller integration is not part of this slice. No APK, push or real-device execution.
