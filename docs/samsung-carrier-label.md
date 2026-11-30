# Samsung carrier label softmod

One optional Samsung-only control, off by default. It modifies only the existing
Secure `icon_blacklist`, with these actual SlimIndicator tokens:

```
slimindicator_home_carrier
slimindicator_lock_carrier
slimindicator_panel_carrier
```

This is a supported-One-UI/QuickStar path, NOT a universal Samsung carrier-label
remover. The enabled QuickStar plugin must actually connect to SystemUI. Merely
installing QuickStar, saving the blacklist or successful read-back does not prove
that the device honors the setting. UI states that limitation. No plugin is
installed or enabled automatically, and no claim is made about this user's
particular phone until tested there.

## Reader verification

Inspected decompiled Samsung SystemUI at immutable repository revision
`30cd25b68f67be792ab78fb46fb9f63af0964522` on 2026-11-30:

https://github.com/488315/samsung_framework/tree/30cd25b68f67be792ab78fb46fb9f63af0964522/SystemUI-Jadx/sources

The following are source evidence, not bundled Samsung code:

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
Boot/update reapply merges saved hide tokens into the current blacklist without
changing other entries, and does not re-hide after the feature has been disabled.
Existing direct-boot-protected Softmod preferences are reused. Errors fail
without throwing; read-back is NOT rendered-UI proof.

## Actual tests

`python3 tests/softmod_settings_test.py` passed all 37 tests, including null versus
empty round trips, null with unrelated external additions, preexisting carrier
preservation, failed put/readback/policy commit followed by external carrier-token
addition and retry, ambiguous provider writes, unresolved rollback, failed journal
cleanup, in-memory edits after false preference commit, and idempotent boot.
These run production source with fake Settings on Robolectric API28, not a
physical Samsung UI. Full production PUBLISH_APK=0 build passed strict DEX and
VLC resource checks. No install, device setting change or APK publication.
