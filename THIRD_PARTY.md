# Third-party components

KitsunebiHome is GPLv3. This file lists what is bundled or fetched at build time. It is an inventory, not legal advice or a compatibility guarantee. Items marked UNVERIFIED still need a check against the primary source.

## Libraries

| Component | Version | License | Source |
| --- | --- | --- | --- |
| libVLC (VideoLAN, libvlc-all AAR) | 3.6.0 (native 3.0.21 patch level) | LGPL-2.1-or-later (VLC core and libvlc); individual codec and plugin modules carry their own licenses, UNVERIFIED per module | https://repo.maven.apache.org/maven2/org/videolan/android/libvlc-all/3.6.0/ , SHA256 cd1855371bc0008e89ef7ec1fcb0042e740ee185d79408193f02d3824c88cb61 , fetched by tools/bootstrap-vlc.sh |
| dadb | 2.0.0 | Apache-2.0 | https://github.com/mobile-dev-inc/dadb |
| Kotlin stdlib | 1.9.25 | Apache-2.0 | https://github.com/JetBrains/kotlin |
| Okio | 3.9.1 | Apache-2.0 | https://github.com/square/okio |
| JetBrains annotations | 13.0 | Apache-2.0 | https://github.com/JetBrains/java-annotations |
| AndroidX (annotation, collection, core, core-ktx, customview, lifecycle, recyclerview, versionedparcelable, concurrent-futures, listenablefuture) | see libs/androidx | Apache-2.0 (assets/licenses/androidx-apache-2.0.txt) | https://maven.google.com |

Build-time only, not shipped: R8 8.3.37, dexlib2 2.5.2 with util, Guava 31.1, jsr305, failureaccess, AAPT2. Fetched with pinned hashes by the scripts in tools/.

libVLC is LGPL. Users can replace it: the AAR is fetched from Maven Central by the pinned URL above and the app build is open under GPLv3. The libVLC corresponding source is published by VideoLAN at https://code.videolan.org/videolan/vlc-android and https://code.videolan.org/videolan/vlc . The exact source tag for 3.6.0 is UNVERIFIED here.

## Assets

| Asset | License | Notes |
| --- | --- | --- |
| Audio codec flag icons (res/drawable audio_flag_*, video_flag_*) | CC-BY-SA-4.0 | From Kodi skin.estuary by phil65 (Team Kodi), commit 3b37f5165a28b1c761609fd910a190976c1e6e89. Renamed, tinted at display time. Codec logos may be trademarks of their owners. See assets/licenses/estuary-audio-flags.txt. Estuary code is GPL-2.0 and not used here. |
| F-Droid logo | CC-BY-SA-3.0 | https://github.com/f-droid/artwork , see assets/licenses/fdroid-logo.txt |
| Press Start 2P font | SIL OFL 1.1 | Copyright 2012 The Press Start 2P Project Authors. See assets/licenses/PressStart2P-OFL.txt and FONTLOG. |
| Remote button icons | GPLv3 | Original self-drawn vectors, generic style. No Amazon assets are bundled. Status of replacing any earlier files: UNVERIFIED, tracked separately. |

## Known open questions

- CC-BY-SA material is bundled in a GPLv3 app. Keeping the artwork as separately licensed files with attribution is the approach here. One-way CC-BY-SA-4.0 to GPLv3 compatibility is stated by Creative Commons, but CC-BY-SA-3.0 (F-Droid logo) is not covered. Consider replacing the F-Droid logo if this matters to you.
- The per-module license set inside the libVLC AAR has not been enumerated.

| AndroidX DynamicAnimation (Java AAR) | 1.1.0 | Apache-2.0 (assets/licenses/androidx-apache-2.0.txt) | https://developer.android.com/jetpack/androidx/releases/dynamicanimation ; fetched by tools/bootstrap-androidx-runtime.sh |
