# NM Remote for Android phones

[Download the signed Android 1.0.5 APK](https://github.com/araj3539/NM-Remote/releases/download/android-v1.0.5/NM-Remote-Android-1.0.5.apk) · [Release notes and checksum](https://github.com/araj3539/NM-Remote/releases/tag/android-v1.0.5)

This independent Android client adapts [araj3539/NM-Remote at 91c17db](https://github.com/araj3539/NM-Remote/tree/91c17db13a052f6047cf94969f507e56590cf277). It has a native touchscreen interface and Media3 player. It needs Android 8.0 or newer, Android System WebView for site access and an internet connection. The package ID is `local.tv.nmremote.phone`.

## Install and use

1. Transfer the signed APK to your phone. Open it in Files and select **Install**. If prompted, allow that file manager to install apps for this installation. You can turn that permission off again afterwards.
2. Open **NM Remote** to go straight to Home. If the connection fails, tap **Try again** on Home. Use the three-dot menu to refresh the catalogue.
3. Browse Home, Movies or Series. Swipe through a row, tap a title for details, and choose a season and episode when available. Search combines the available providers. Tap a provider to keep only its results.
4. Tap **Play** for native playback. Tap a playing video to show controls. Drag the seek bar, skip ten seconds, or use playback settings to choose a quality, audio track, subtitle track or subtitle size. Options depend on the stream and phone. Rotate the phone or tap the rotate button. Back returns to the previous screen.

Only use content you have permission to access. Service availability, supported titles, streaming formats and sign-in rules are outside the app’s control. The APK contains no catalogue, subscription or video files. There is no Android TV launcher or remote-control interface.

## Direct catalogue and playback

The app first tries [net11.cc](https://net11.cc/home) for Home, Movies and Series. Android System WebView renders the page in the background. The app reads the displayed rows, poster IDs and title information into its own interface. This integration is experimental. Site changes, mobile redirects and verification requirements can prevent it from working.

The app never opens a browser tab for browsing or playback. If the site requires verification and the TV service cannot serve the request, **Verify on net11.cc** opens an optional in-app verification screen. You can cancel it. WebView manages its own cookies and site storage. The app does not copy those cookies into the TV client or player.

After you tap **Play**, the app checks the selected title for a direct HTTPS HLS, MP4 or WebM source suitable for Media3. Browser-only sources, protected streams and media requiring browser cookies may be unavailable. The existing TV service can supply the catalogue, other providers, episodes and playback when available. Only playback requests to that service use its shared TV code. If neither source works, the app shows an error and keeps you in the native interface.

## When the catalogue is unavailable

After each successful load, the app saves a copy of that section’s public titles, descriptions and stable artwork links in its private cache for up to seven days. Android may clear this cache. Saved pages appear while the app refreshes. Artwork, details, search and video still need their respective services. On a first launch during an outage there may be no saved titles.

The app retries a temporary catalogue failure once after 20 seconds while the section is open. You can also press **Try again** or **Retry**. A successful refresh automatically replaces the saved titles. GitHub update checks are independent of the catalogue.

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

- `Catalog.java` parses the original catalogue formats, validates IDs, merges provider search results and checks URLs.
- `Net11.java`, `SiteReader.java` and `assets/catalogue.js` adapt the rendered site. Run `node --test tests/catalogue.test.cjs` in the Android folder for the local page fixtures. The tests use simulated pages. Live site verification and media availability depend on the phone and service.
- `Service.java` sends bounded HTTPS requests to the service. The app keeps the session token in memory and sends it only to the API. Artwork and media requests use separate clients. The service receives sign-in codes, search terms and selections. Media hosts receive playback requests and the supplied referrer when applicable.
- `MainActivity.java` and `Ui.java` provide the phone interface, session handling, scrolling rows, provider filters and episode lists. `WatchActivity.java` uses AndroidX Media3 for HLS playback. Device-specific webOS decoder diagnostics and manual subtitle timing offsets are omitted.
- JUnit and Robolectric tests exercise the catalogue, recommendation ranking, saved progress, gestures and controls, episode handoff, offline retry, search, release selection and download integrity. Media3 tests parse an HLS master playlist and detect video and audio in the repository's local color-bar fixture. The first build downloads test dependencies. Hardware decoding and physical installation are outside the scope of these tests.
- The screenshots in `previews/` are Android UI renders from the tests using fictional titles and placeholder artwork.

## Credits

Original NM Remote code and artwork are covered by the included [MIT license](LICENSE). The bundled Manrope fonts and their [SIL Open Font License](app/src/main/assets/Manrope-OFL.txt) come from the original project. The app uses [AndroidX Media3](https://github.com/androidx/media) and [RecyclerView](https://developer.android.com/jetpack/androidx/releases/recyclerview) under the Apache License 2.0. Provider names identify catalogue sources. NM Remote is independent of NetMirror and those providers.
