# NM Remote for Android phones

[Download the signed Android 1.0.7 APK](https://github.com/araj3539/NM-Remote/releases/download/android-v1.0.7/NM-Remote-Android-1.0.7.apk) · [Release notes and checksum](https://github.com/araj3539/NM-Remote/releases/tag/android-v1.0.7)

This independent Android client adapts [araj3539/NM-Remote at 91c17db](https://github.com/araj3539/NM-Remote/tree/91c17db13a052f6047cf94969f507e56590cf277). It uses the 1.0.4 phone interface and native player with the [netmirror.mov](https://netmirror.mov/) catalogue. Android 8.0 or newer, an up-to-date Android System WebView and internet access are required. The package ID is `local.tv.nmremote.phone`.

## Install and use

1. Transfer the signed APK to your phone. Open it in Files and select **Install**. If prompted, allow that file manager to install apps for this installation. You can turn that permission off again afterwards.
2. Open **NM Remote** to go straight to Home. Use **⋯ → Refresh** to reload the current section.
3. Browse Home, Movies or Series, or search by title. Tap a card to see its details and select a season and episode when available. The site controls which titles and editions appear.
4. Tap **Play**. The app uses Media3 for compatible direct streams. If a watch page only offers an embedded player, it opens inside NM Remote with a **Provider player** label. You may need to tap the provider’s play button. The provider controls quality, captions, advertising and availability. Back exits fullscreen or returns to the app.

The app does not open an external browser. Provider playback has its own controls and does not sync position with the native player. The native controls and progress features below apply to direct streams. Previous versions’ local history remains on the phone, but entries from the previous catalogue are excluded from Continue watching because the new site uses different identifiers.

Only use content you have permission to access. Service availability, supported titles, streaming formats and sign-in rules are outside the app’s control. The APK contains no catalogue, subscription or video files. There is no Android TV launcher or remote-control interface.

## Home recommendations

**Discover today** rotates through different categories. After you watch or like titles, **Picked for you** favors catalogue rows containing those titles. Each row contributes at most three suggestions. Tap **Shuffle** for a different mix. The app removes duplicate cards across Home and leaves Movies, Series and Search available for exploring the full catalogue.

Choose **More like this** in Details, or long-press a Home card to like it or hide it. **Continue watching** remembers your place by provider and episode. Long-press a progress card to remove it. Use **⋯ → Reset recommendations and history** to clear progress, likes and hidden titles on this phone.

Viewing history stays on the phone. It holds up to 60 playback records, including title and episode IDs, playback times, names and public artwork paths. The app never puts playback links, session tokens or search queries in this history.

## Player controls

![Landscape playback controls over the local dusk test image](previews/player.png)

| Gesture or control | Action |
| --- | --- |
| Tap the picture | Show or hide controls |
| Double-tap left, center or right | Skip back ten seconds, play or pause, or skip forward ten seconds |
| Swipe up or down | Adjust this window's brightness on the left, or the player's volume on the right |
| Lock | Prevent accidental touches. Tap again to reveal the unlock button |
| Speed and Audio | Choose a speed from 0.5× to 2× or a supported audio track |
| CC and settings | Choose subtitles, subtitle size, quality or **Start over** |
| Fit and rotate | Fit the video, fill the screen with cropping, or change orientation |
| Picture in picture | Watch in a small floating player on supported phones |
| Next episode | Play the next available episode in the selected season |

Playback speed, caption size and available language preferences are remembered. When the connection drops, the player makes up to two automatic recovery attempts, requesting a new stream link when needed. It then offers a manual retry. Track availability depends on the video and the device.

## In-app updates

Install version 1.0.2 or later once to enable updates. When you open the app, it checks [the Android release feed](https://raw.githubusercontent.com/araj3539/NM-Remote/main/android/update.json) in the background if the last successful check was at least 24 hours ago. A failed check leaves browsing available. You can also open **⋯ → Check for updates** at any time.

When **Update** appears beside the menu, tap it to see the release notes and download size. Choose **Download** to fetch the APK directly from GitHub. The app verifies its size, SHA-256 hash, package name, version and signing certificate. Choose **Install**, allow installation from NM Remote if Android asks, and confirm in the system installer. You can decline and continue browsing. These requests go to GitHub without a NetMirror session.

## Build

Use Android Studio with JDK 17, SDK platform 35 and Android Build Tools 35.0.0. Open the extracted directory containing `settings.gradle`. On Windows run the following commands from that directory.

~~~powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
.\gradlew.bat assembleRelease
~~~

The debug APK is in `app/build/outputs/apk/debug/`. The release task produces an unsigned APK in `app/build/outputs/apk/release/`. Use your own signing configuration for distribution. An in-place update requires the same application ID, the original signing key and a higher version code. Keep signing material private. No signing key, passwords or local SDK caches are included in this project.

## Publish a phone update

Push or merge a change to the phone app on `main`. The [Android phone release workflow](https://github.com/araj3539/NM-Remote/actions/workflows/android-release.yml) runs for `android/app/src/main/**`, the app and project Gradle files, and the Gradle wrapper. Changes only to documentation, tests, the feed or webOS do not publish a new phone version.

1. Start from current `main`. The publisher commits the feed and download links back to the branch, so pull those changes before the next push.
2. Use a short, user-facing commit subject. It becomes the in-app release note. The workflow increments both the patch version and Android version code from `update.json`. No manual version edit or tag is needed.
3. GitHub runs the tests, lint and release build without signing secrets. A separate job signs the tested artifact, verifies the package and original certificate, publishes an `android-vX.Y.Z` release, downloads it for comparison, and updates the feed. The webOS Latest link stays unchanged.
4. Check the Actions run if a release is missing. The app keeps offering the last verified release until the feed is updated. A manual run on `main` can retry a failed release. A commit already recorded in the feed is skipped.

### Release configuration

The `android-release` GitHub environment restricts deployment to the `main` branch. It holds `ANDROID_KEYSTORE_BASE64` (the PKCS12 phone keystore with alias `nmphone`) and `ANDROID_STORE_PASSWORD`. Keep an independent secure backup of the original signing key. Anyone able to modify a workflow on `main` can potentially use these credentials. Restrict write access accordingly.

The repository variable `ANDROID_SIGNING` must be `github` for publication. Clearing it leaves the test and build job enabled and pauses signing. Only the publishing job requests write access to releases and the branch. Forks must use their own signing identity, repository links and feed.

## Architecture and checks

- `Service.java` and `MovPages.java` use Android System WebView to load the site's public pages. `assets/mov.js` reads the rendered rows, search results, details and season controls. Site layout changes can affect these views. The site receives catalogue requests, searches and selections. WebView manages its own site storage.
- `MainActivity.java` and `Ui.java` provide native navigation. `WatchActivity.java` uses AndroidX Media3. `ProviderActivity.java` is restricted to the site's movie and series watch pages. The app does not read inside third-party frames. Provider streams can require additional actions or be unavailable on some devices.
- Run `node --test tests/mov.test.cjs` from this folder to check the catalogue script against local fixtures.
- JUnit and Robolectric tests exercise the catalogue, recommendation ranking, saved progress, gestures and controls, episode handoff, in-app provider playback routing, retry, search, release selection and download integrity. Media3 tests parse an HLS master playlist and detect video and audio in the repository's local color-bar fixture. The first build downloads test dependencies. Hardware decoding and physical installation are outside the scope of these tests.
- The screenshots in `previews/` are Android UI renders from the tests using fictional titles and placeholder artwork.

## Credits

Original NM Remote code and artwork are covered by the included [MIT license](LICENSE). The bundled Manrope fonts and their [SIL Open Font License](app/src/main/assets/Manrope-OFL.txt) come from the original project. The app uses [AndroidX Media3](https://github.com/androidx/media) and [RecyclerView](https://developer.android.com/jetpack/androidx/releases/recyclerview) under the Apache License 2.0. Provider names identify catalogue sources. NM Remote is independent of NetMirror and those providers.
