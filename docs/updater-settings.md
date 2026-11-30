Native TV management uses existing orange-framed OSD rows, scroll bounds and crisp text. App progress updates labels in place without replacing focused rows. Empty and unreadable-store states are explicit.

Update and Update All submit background requests only. Play-origin apps are always labeled skipped and never offer install/approval. Production runner must independently repeat Play exclusion before every backend dispatch. Pending Android approval is surfaced honestly. The current adapter directs users to the existing Android installer notification; it does not fabricate a persisted approval capability.

GitHub, direct HTTPS APK and F-Droid sources track already-installed packages. The current installed PackageManager signer exact set is always the trust authority, not user-entered pins and never a certificate from a fetched download. There is NO manual APK signer entry or approval. App details may display current installed certificates read-only from the adapter.

Only F-Droid requires an explicit repository signing certificate SHA256 pin. Full bytes are displayed and must be confirmed through an unchecked verification checkbox before adding. No trust-on-first-use. GitHub/direct sources use one Add source action without fingerprint friction. Self source pre-fills SandwolfGames465/KitsunebiHome.

Nightly update option says 2 AM local and starts off until enabled. Install method is an explicit Android installer, ADB loopback or root choice. Permission status comes from cached controller data; no network/shell/probes run on the UI thread, no silent backend escalation.

Busy/unknown operations block new install requests, backend changes and source changes. Pending approval is shown as waiting, with the existing Android installer notification as the available review route. No force-clear or timeout-based journal release exists. Controller is the cached integration seam, worker must revalidate before dispatch.

Sixteen passing Robolectric fake-controller tests cover URL/package/source validation, mandatory repository pin and approval, ordinary-source no-pin regression, Play exclusion, busy blocking, initial read-only/off state, focus-row reuse, explicit actions, state read failures and confirmation races. The serialized run passed 16 tests with no failures; see /home/kit/updater-settings-tests.log. No hardware/settings/install/reboot operations performed.
