Shizuku install service boundary

The existing explicitly authorized Shizuku UserService now owns a verified install endpoint and delegates separate execute/cancel transactions. Its boundary checks host execution identity and calling app UID before descriptor decoding. Only synchronous bounded typed requests and replies are accepted. Cancellation invalidates the endpoint but cannot prove installation completion. Service teardown closes both endpoints. UserService version advances to 2 so a retained old host cannot be mistaken for support.

No updater client or transport wiring in this slice. No authorization-entry placement change or manifest export.

Production javac and D8 min API21 passed. Exact-tree run permission-batch-full-25b6948a-452f-4831-bf6e-5388aea14c35 validated 48 expected classes, 562 tests, zero failures/errors and three skips, matching hashes and exit receipt. No APK, push or physical-device validation.
