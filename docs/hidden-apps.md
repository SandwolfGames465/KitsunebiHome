Per-package launcher visibility

Hold an Apps or Games icon, or use its controller menu, and choose Hide. The package remains installed and enabled. General Settings > Hidden apps has checked entries; clearing a check restores that package. Missing packages remain manageable and stay hidden after reinstall until explicitly restored.

Apps, Games, Home favorites, recent apps, both dock rows, folder contents and the existing app search filter the saved hidden package set. This is launcher visibility, not an Android security boundary or package-disable operation. Saved Home, dock, recent and folder records are not rewritten, so unhide restores their saved order and slots. The launcher cannot hide itself.

Acceptance

Seventeen production Activity Robolectric tests pass, including API21 and API34 lifecycle variants, controller-menu reachability, folder/search visibility, both dock rows, missing packages and unchanged Android package/component state. Fixtures register real fake package resolver entries, model reinstalls without a stale simulated deletion tombstone, and supply the simulated overlay/storage platform permissions. They do not establish physical device behavior.

python3 tests/hidden_apps_activity_test.py
python3 tests/home_removal_test.py

Logs are /home/kit/hidden-apps-fixed-tests.log and /home/kit/hidden-home-removal-tests.log (66 removal checks). The full signed build passed strict DEX reference closure with zero unresolved classes and all 13 libVLC resource references, /home/kit/hidden-apps-build.log. No installation, reboot or APK publication was performed.
