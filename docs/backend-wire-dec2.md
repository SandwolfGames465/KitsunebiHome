Bounded same-UID Binder endpoint slice

BackendOperationWire uses a fixed version 1 schema, explicit operation/permission/appop/result numeric mappings (not enum ordinals), a 512-byte maximum request, and a 65536+128-byte maximum reply. Request parcel size is checked before token decoding. No Bundle, Parcelable, Serializable, command text, package/user/path input or caller-selected timeout is decoded.

The decoder rejects unknown IDs, wrong interface tokens, invalid boolean flags, trailing bytes and invalid output lengths. It validates both the explicit byte count and Parcel array prefix plus padded frame length before allocating the bounded response array.

BackendOperationBinder enforces the pinned same-app UID before request decoding or execution. EXECUTE accepts only this bounded typed schema. CANCEL requires a token-only frame and invalidates the owned endpoint; it is not proof that an operation/transaction was cancelled. One-way operation calls are rejected so replies cannot disappear behind an assumed success.

The constructor currently refuses an owner UID different from the endpoint process UID. This deliberately blocks privileged UserService hosting with root/shell identity until verified target-app user binding exists; it must not be bypassed by reading caller-supplied package/user fields. No component is exported or declared in the manifest. No Binder has yet been delivered to a caller.

Focused tests use real Parcel serialization and direct onTransact invocation in Robolectric, including UID denial before process dispatch. These are NOT cross-process kernel Binder tests, NOT Shizuku UserService proof, and NOT actual device grant/reboot tests. The separate local process endpoint passed its own child-process/deadline tests before this slice. No client death/deadline adapter or remote service connection is claimed in this commit.

Fresh focused evidence: /home/kit/backend-wire-focused-xml-dec2 on android, 12 tests, zero failures/errors. Await fresh full-suite XML and production compile/D8 before accepting this slice.

Accepted checkpoint: fresh full suite 33 classes, 443 tests, zero failures/errors, three existing skips, exit zero. Evidence /home/kit/backend-wire-full-xml-dec2 and /home/kit/backend-wire-full-summary-dec2.json on android. Focused 12 tests passed. Production javac and D8 --min-api 21 passed in /home/kit/backend-wire-proof-dec2 (javac.log, d8.log and dex). These are local Binder/Parcel tests, not device cross-process or privilege acceptance.
