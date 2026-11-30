The loose-file branch in MediaPage.folders previously passed File.listFiles() directly to Arrays.sort(). Android returns null when a directory is unavailable, inaccessible, or no longer a directory. That killed the background scan before its UI completion runnable, left Scanning... displayed, and prevented later configured folders from appearing.

The staged production change is one conditional on that same line. A null listing becomes an empty temporary array before sorting. It does not delete or rewrite preferences, persisted library entries, unavailable file URIs, favorites, dock entries, or files. Existing configured sources remain visible with zero currently available files, and a later scan can find returning storage using the exact same configuration. Existing walkFile already handles null listings and is unchanged. No general reset, error swallowing framework, or unrelated refactor is added.

StaleMediaStateTest has four offline filesystem cases. Missing loose audiobooks are scanned twice to check repeatability and completion. Missing loose music alongside an ordinary missing folder verifies that both configured sources remain represented. Returning storage is scanned before and after fixture files appear and verifies that only direct audio files count. A loose path that has become a regular file verifies that a null listing cannot abort a later valid source.

The fixture calls the actual production MediaPage.folders, real background worker, actual main-thread completion, real Android views under Robolectric, and real SharedPreferences. It attaches a MainActivity without running onCreate to avoid unrelated updater, widget, and launcher startup. It snapshots all seeded preferences immediately before each scan and checks exact equality after starting and after completing. Other unavailable lib_* entries, favorites, and dock values are included. It does not claim hardware hot-unplug coverage, SAF-provider failure coverage, cached track-list preservation, or full launcher lifecycle coverage.

No JVM, build, git operation, repository edit, network request, or device write was performed while staging. Fixtures and the offline runner have not been executed yet. Python syntax is checked without launching a JVM. The runner copies production sources and the stage overlay into a temporary directory and uses Maven offline mode plus Robolectric's offline SDK directory, pointing only at already-cached jars. Missing cached dependencies cause failure instead of network access.

Before integration, run this command serially when JVM ownership is granted.

STALE_MEDIA_REPO=/home/kit/KitsunebiHome STALE_MEDIA_STAGE=/home/kit/stale-media-stage python3 /home/kit/stale-media-stage/tests/stale_media_state_test.py

After integration the same runner can execute from the checkout with no overlay environment variables.
