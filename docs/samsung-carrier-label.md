# Samsung carrier label softmod

One optional Samsung-only control, off by default. It modifies only the existing
Secure `icon_blacklist`, with these actual SlimIndicator tokens:

```
slimindicator_home_carrier
slimindicator_lock_carrier
slimindicator_panel_carrier
```

The user tested carrier hiding **without QuickStar or Good Lock** and reported
that SystemUI resets the setting on reboot without it. That direct observation
supersedes the earlier claim that the plugin is always required. The toggle is
offered on Samsung devices without checking for either package. Firmware support
can still vary; saving a setting is not rendered-UI proof. Nothing installs,
enables or requires a plugin.

## Reader verification

Inspected decompiled Samsung SystemUI at immutable repository revision
`30cd25b68f67be792ab78fb46fb9f63af0964522` on 2026-11-30:

https://github.com/488315/samsung_framework/tree/30cd25b68f67be792ab78fb46fb9f63af0964522/SystemUI-Jadx/sources

The following are source evidence for that particular decompiled firmware, not
bundled Samsung code or proof that every firmware requires the plugin. Its
connected-plugin gates do not override the user's successful test without it:

`com/samsung/systemui/splugins/slimindicator/SPluginSlimIndicatorModel.java`
defines all three carrier tokens and the `icon_blacklist` key.

`com/android/systemui/slimindicator/SlimIndicatorViewMediatorImpl.java`
receives TunerService changes to `icon_blacklist`, updates separate home, lock
and panel disabled flags, then notifies subscribers. These are NOT aliases of
the same token, so hiding adds all three.

`com/android/systemui/statusbar/phone/CarrierHomeLogoViewController.java`
reads `mIsHomeCarrierDisabled` only when `mIsSPluginConnected` is true.

`com/android/keyguard/CarrierText.java#setVisibility` independently reads
`mIsLockCarrierDisabled`, again gated by `mIsSPluginConnected`. The lock-screen
helper calls back into this override when its QuickStar style changes.

`com/android/systemui/shade/carrier/ShadeCarrierGroupController.java`
reads `mIsPanelCarrierDisabled` separately, gated by the same connected-plugin
state. This verifies the panel token instead of assuming lock implies panel.

`com/android/systemui/util/SettingsHelper.java#isCarrierLogoEnabled`
also reads **System** `status_bar_show_network_information`, true only when 1;
it is a System int item with default 1. `CarrierHomeLogoViewController` observes
its System URI, and `CarrierLogoVisibilityManager#getVisible` includes that flag.
This is a home-logo-specific path, not an established universal lock-label
setting. We intentionally DO NOT write this key, change namespace, or treat it
as a fallback. No invented `status_bar_show_carrier` key is used.

## Restore, permissions and boot

The control is visible only for `Build.MANUFACTURER` Samsung (case insensitive).
The write helper and boot reapply also check manufacturer, not only the UI.
Every write requires the existing WRITE_SECURE_SETTINGS grant.

On initial hide it saves which of the three tokens were absent and whether the
provider value was null (absent), rather than an explicit empty override. Hiding preserves
all current unrelated entries, order and preexisting carrier tokens, adding only
missing carrier tokens once. Repeated hide does not replace the original restore
mask. Turning off removes only the tokens this feature added, preserving any
preexisting hidden carriers and other tools' unrelated additions. The feature
does not own or overwrite a full blacklist snapshot. No Settings.System values
are touched. Blacklist updates are the existing provider's read/merge/write,
not a cross-process compare-and-swap; concurrent external edits cannot be made
atomic through the Settings API. External tools changing the exact same owned
tokens while this feature is enabled cannot be distinguished from our writes.

The mask and a pending-enable journal are committed before the provider write;
boot policy is enabled only after successful write/read-back and policy commit.
A failed initial enable removes only its owned tokens from a fresh provider read,
preserving external unrelated additions. Verified rollback clears the mask so a
later enable recaptures ownership, rather than adopting tokens added externally
after the failure. Unknown/refused rollback or journal cleanup retains ownership
and must be reconciled before retry. A false SharedPreferences commit can still
edit the in-memory map; failure paths restore the journal as well.

Restore returns null only when the original value was null and no tokens remain
after removing ours. An original empty string stays empty. External additions
prevent null restoration. Off without any transaction makes no provider write.
Established-policy failures retain ownership for retry instead of resetting a
whole blacklist snapshot. As with all Settings read/merge/write operations,
there is no cross-process CAS and same-token external ownership is unknowable.
Boot/update reapply merges only missing owned carrier tokens into the current blacklist without
changing other entries, and does not re-hide after the feature has been disabled.
Existing direct-boot-protected Softmod preferences are reused. Errors fail
without throwing; read-back is NOT rendered-UI proof.

## Reset recovery and lifecycle

An exact-URI ContentObserver watches Secure icon_blacklist while enabled, permitted
and attached to the existing HomeKeyService accessibility-service lifecycle or
MainActivity lifecycle. Both share one observer by identity-counted owners.
Repeated service connection or activity resume cannot register duplicate
observers. Service unbind/destroy and activity destroy remove their ownership;
last detach removes observer, preference listener and all delayed callbacks.
Reconnect/resume reattaches and reads the actual current value immediately.
The preference listener remains only while a host is attached so enabling can
start observation and disabling tears it down immediately.

Notifications coalesce for 300 ms. Fresh read/merge/write adds only missing
tokens recorded in the original ownership mask. It preserves all other entries,
does not recapture ownership, and ignores pending initial-enable transactions.
Idempotent reads prevent our own provider notifications from writing again.
Four repairs per fixed 60-second window are allowed, then recovery is
suspended until the control is toggled off/on or all hosts end and reconnect.
This bounds rapid external same-token write fights. Unrelated external entries
are never intentionally removed; the Settings provider has no public CAS.

At boot/update the existing immediate reapply still runs. After user unlock a
one-shot JobScheduler job provides a finite 65-second settling window with the
same observer and checks at 1, 5, 15 and 60 seconds. The same finite startup
checks run on a new observer attachment, covering late SystemUI startup or a
missed initial notification. No background/foreground service is launched from
the boot receiver. The job is not persisted, periodic, or rescheduled forever;
stop/destroy removes its ownership and callbacks. Other live hosts retain theirs.
LOCKED_BOOT_COMPLETED uses only the existing device-protected immediate reapply;
BOOT_COMPLETED arranges the settling job. JobScheduler timing is OS-controlled,
not an exact deadline, and background restrictions may delay or prevent execution.

There is no public reliable SystemUI-restart broadcast used here. A restart that
resets the key is recovered through the actual provider change notification;
a restart that preserves the key needs no new write. No claim is made to detect
the SystemUI process itself. Outside a live host or the finite boot job, the app
cannot promise continuous monitoring. On process death observation stops and is
restored on the next host connection/resume. Every check/write rechecks permission,
manufacturer, enabled state and journal. Detected revocation/provider failure
detaches the observer and cancels callbacks without discarding the restore
journal. There is no public permission-change listener for this signature grant;
without an event, revocation is noticed on the next check or lifecycle refresh,
and OS process termination also drops the observer.

Fresh Android references read 2026-11-30 (chub has no Android framework entry):
https://developer.android.com/reference/android/database/ContentObserver
https://developer.android.com/about/versions/oreo/background
https://developer.android.com/reference/android/app/job/JobService.html

## Actual tests

python3 tests/softmod_settings_test.py passed all 55 tests with production source
on Robolectric API28.
The original 37 tests retain null versus empty round trips, external additions,
preexisting carrier preservation, failed put/readback/policy commit and retry,
ambiguous writes, unresolved rollback and failed journal cleanup.
Eighteen new tests cover real ContentResolver notification delivery against a
fake Settings store, late boot reset after the early checks, idempotent duplicate
callbacks, queued repair cancelled by off, revocation, teardown/reconnect, owned
versus unowned tokens, rapid reset suspension, provider refusal, manufacturer and
pending-journal gates, enable without any QuickStar package, boot-job scheduling
gates, job stop/destroy, duplicate shared-owner lifecycle, exact value preservation
without missing tokens, and empty ownership preserving null.
These simulate key reset/reconnection, NOT a physical SystemUI restart or Samsung
hardware. Full production PUBLISH_APK=0 build passed strict DEX (zero unresolved
class references) and VLC resource checks (all 13 bytecode references resolved). No install, device setting change, reboot or APK publication.
