# Durable permission setup after mode handoff

A persisted explicit Root or ADB Helper choice now carries an autoGrant request. Old journals default to no request, so merely upgrading, opening setup or having grants never implies consent. Normal clears an undispatched request without releasing an active operation.

Verified installer/countdown completion applies the pending mode and schedules setup. MainActivity can resume that durable request after process recreation, authenticating the selected ADB helper first when needed. The batch still owns a separate UUID and receipt, not the installer token.

Only the matching terminal permission receipt consumes the effective mode's request. A different queued mode keeps its own request. IN_FLIGHT work remains pinned even after restart or positive permission readback. Same-mode provider/inventory failures do not schedule a retry loop. A different queued mode may start after the current worker has closed its connection.

Shizuku authorization-entry placement is unchanged. This does not establish physical Root, ADB or Shizuku behavior.

Corrected retry-guard revision passed unique run permission-batch-full-eeefb160-93bd-4fd6-a823-cafa60bb3fc9 on android: 44 classes, 542 tests, zero failures/errors, three skips, exit receipt 0. All 346 source/resource/test hashes match the default worktree. Expected XML inventory and unchanged hashes revalidated. Production javac and D8 min21 passed at /home/kit/permission-pending-proof2-dec2. Earlier 8462a5f3 predates the guard and is not current proof.
