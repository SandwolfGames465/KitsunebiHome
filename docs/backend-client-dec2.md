Pinned Binder client deadline/death slice

BackendOperationClient uses only its supplied Binder. It does not discover or authorize a provider, infer operation capability from identity, reconnect, retry a transaction or fall back to another backend.

There is one synchronous transact worker and no queue. The caller waits for the fixed request deadline (the test seam may shorten but cannot extend it). Cancellation, deadline expiry, Binder death, transact refusal and malformed replies invalidate this client. A potentially blocked Binder transaction is never assumed interruptible. Its worker is not replaced. A late reply cannot make the invalidated connection usable again.

A separate single worker/no-queue cancellation request prevents a remote CANCEL from blocking the waiting caller. CANCEL remains best effort and never releases an install/reboot reservation. Death unlinks the recipient, interrupts waiting work and prevents new requests. Resources are caller-owned and must be closed.

The operation-dispatched marker is conservative at the transact boundary. It is not evidence that the remote command ran. Unknown results require durable reconciliation when possibly dispatched. Successful command exit still does not prove grant readback or a completed reboot.

Focused evidence on android: /home/kit/backend-client-focused-xml-dec2, nine tests with no failures/errors. Coverage includes a real Parcel/local Binder roundtrip, malformed/unsupported replies, close, active death, overlap and a deliberately interruption-ignoring local Binder transaction. These tests are not kernel cross-process or real Shizuku/root tests. No caller/manifest/migration/auth UI changes are part of this slice. Full suite and min-API21 D8 remain acceptance gates.

Accepted checkpoint: fresh full suite exit zero, 34 classes, 452 tests, zero failures/errors, three existing skips. Evidence on android: /home/kit/backend-client-full-xml-dec2 and /home/kit/backend-client-full-summary-dec2.json. Production javac and D8 --min-api 21 passed in /home/kit/backend-client-proof-dec2. Scope remains local Binder/Parcel tests, not cross-process privilege acceptance.
