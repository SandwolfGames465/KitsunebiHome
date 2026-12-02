First independent operation protocol slice

This is a validator and immutable request/result contract only. There is no transport dispatch, Binder IPC, root command execution, timeout scheduler, capability probe or caller wiring in this commit. Request timeouts and byte limits are contract requirements for the next adapter, not claims of runtime enforcement. Identity READY still only advertises identity.

Inventory inspected before writing:
AdbLoopback.bootstrap grants own WRITE_SECURE_SETTINGS and DUMP and allows own SYSTEM_ALERT_WINDOW, then delegates saved softmods.
RebootAccess has a fixed reboot and UID probe; the new protocol does not call either existing path.
UpdaterShell already owns typed HELP/CREATE/WRITE/COMMIT and a verified stream/journal engine. Reuse that transaction/ownership design rather than adding raw install session IDs or paths to this protocol. No second installer engine is created.
UpdaterShellTransport already distinguishes command timeout from durable transaction completion; unknown completion must stay reserved for reconciliation.

Initial exact request allowlist:
Own-app grants for WRITE_SECURE_SETTINGS, DUMP, READ_PHONE_STATE, READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE, READ_MEDIA_VIDEO, READ_MEDIA_AUDIO, POST_NOTIFICATIONS and READ_TV_LISTINGS.
Own-app allow-only appops for SYSTEM_ALERT_WINDOW, GET_USAGE_STATS, MANAGE_EXTERNAL_STORAGE, WRITE_SETTINGS and REQUEST_INSTALL_PACKAGES.
Fixed no-argument reboot.

This is intentionally not the completed merged-manifest setup permission/appops inventory. Remaining manifest permission handling, OS-version applicability, device grantability and individual readback evidence remain work. No readiness is inferred from UID, a successful shell exit, or the ability to issue pm/appops. Capabilities are explicit mechanism-level sets; an adapter must supply evidence and individual grant readbacks separately. No production component currently constructs these operation capabilities.

Targets are always the compiled own package and the executing app's Android user, derived locally. Callers cannot supply a package, Android user, path, shell string, permission string, appop string or timeout. All argv values come from enums/fixed strings/local UID. The next wire decoder must reconstruct through validated factories, never deserialize arbitrary enum ordinals, argv arrays or serialized Request objects.

Replies have a 65536-byte maximum and defensive copies. Unknown timeout/disconnect cannot carry terminal exit evidence. Refusal/unsupported/busy cannot claim dispatch. COMPLETED is only a command exit, not proof of grant readback or reboot completion. A future reboot adapter must retain the durable barrier until boot reconciliation, even when command exit is zero. No transaction may be released on timeout.

Focused fresh XML: android /home/kit/backend-operations-focused-xml-dec2, 15 tests, no failures/errors/skips. Test sources compile the complete production tree. Full suite and min-API21 D8 gate must pass before this slice is committed.

Accepted final protocol checkpoint: full suite 31 classes, 422 tests, zero failures/errors, three existing skips, process exit 0. Android evidence /home/kit/backend-operations-full-xml-dec2, /home/kit/backend-operations-full-summary-dec2.json. Production javac and D8 --min-api 21 passed under /home/kit/backend-operations-proof-dec2 (javac.log, d8.log, dex). No application build or remote action.
