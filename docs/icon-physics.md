# Icon rearrangement

Touch and briefly hold an icon, then move past touch slop to lift it. A stationary long press still opens the existing item menu. Move mode is also available in that menu with a remote. Arrows move the placement, OK drops, Back cancels. The options button in Move mode can group with the adjacent target. Ordinary D-pad navigation outside Move mode uses the existing focus policy and tab-strip routing.

Home favorites and both visible dock rows participate. In Apps, choose Custom order before reordering. Alphabetical order remains the default and switching back does not erase the saved custom sequence. Hover near the left or right edge to flip tabs. Center dwell on an eligible app or folder groups on release. Back, interruption, package removal, and multitouch discard an undropped draft.

Home folder migration reads legacy pinnedFolders alongside homeApps. Existing pinned folder names are appended once as URI-encoded ~folder~ placement tokens without rewriting preferences during load. The first committed edit persists those tokens, mirrors the Home folder pins back to pinnedFolders, and preserves legacy folders and f_<name> membership. Folders made from Home or dock pins remain local and do not remove their members from the Apps catalog. Unavailable app pins and inactive dock slots are retained.

A private draft holds order until drop. RecyclerView moves are notified only at slot crossings. Attached cells and the lifted preview animate transforms using the pinned AndroidX Java DynamicAnimation dependency. Device frame pacing and real remote behavior still need device validation.

Validation includes 63 production Activity/model/spring tests, 21 column-regression cases and all 17 Hidden Apps Activity cases. A separate dependency smoke passed 186 assertions on actual API21 ART using the fresh signed production DEX, including View translations/scales/elevation, real AnimationHandler/Choreographer startup, retargeting, convergence and cancellation. This is dependency/runtime evidence, not a claim of device-tested gesture handling or frame pacing.

Reproduce on an already-running API21 emulator with `python3 tools/test-icon-spring-art.py --apk out/KitsunebiHome.apk --serial emulator-5580` after a fresh build. It compiles only a small harness, loads Spring and transitive dependencies from that production DEX, and never installs the APK or launches an Activity.
