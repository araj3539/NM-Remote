# NM Remote for Android phones

[Download the signed Android 1.0.2 APK](https://github.com/araj3539/NM-Remote/releases/download/android-v1.0.2/NM-Remote-Android-1.0.2.apk) · [Release notes and checksum](https://github.com/araj3539/NM-Remote/releases/tag/android-v1.0.2)

This independent Android client adapts [araj3539/NM-Remote at 91c17db](https://github.com/araj3539/NM-Remote/tree/91c17db13a052f6047cf94969f507e56590cf277). It uses the same NetMirror TV service protocol with a native touchscreen interface. It needs Android 8.0 or newer and an internet connection. The package ID is `local.tv.nmremote.phone`.

## Install and use

1. Transfer the signed APK to your phone. Open it in Files and select **Install**. If prompted, allow that file manager to install apps for this installation. You can turn that permission off again afterwards.
2. Open **NM Remote** to go straight to Home. Browsing and search send no code or session token. If the connection fails, tap **Try again** on Home. Use the three-dot menu to refresh the catalogue.
3. Browse Home, Movies or Series. Swipe through a row, tap a title for details, and choose a season and episode when available. Search combines the available providers. Tap a provider to keep only its results.
4. The first time you tap **Play**, the app requests a playback session using the service’s shared TV code. If the service declines, you can keep browsing. Tap a playing video to show controls. Drag the seek bar, skip ten seconds, or use playback settings to choose a quality, audio track, subtitle track or subtitle size. Options depend on the stream and phone. Rotate the phone or tap the rotate button. Back returns to the previous screen.

Only use content you have permission to access. Service availability, supported titles, streaming formats and sign-in rules are outside the app’s control. The APK contains no catalogue, subscription or video files. There is no Android TV launcher or remote-control interface.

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

1. Increment `versionCode` and set a new three-part `versionName` in `app/build.gradle`. Run the checks above. Sign the release with the original phone key and name it `NM-Remote-Android-X.Y.Z.apk`. The signing key belongs outside the repository.
2. Push the tested source. Create a GitHub release tagged `android-vX.Y.Z` at that commit and upload the signed file. Use `gh release create android-vX.Y.Z NM-Remote-Android-X.Y.Z.apk --latest=false --generate-notes` so webOS users keep their current Latest link.
3. From this directory, with Java on PATH, run `python prepare_update.py NM-Remote-Android-X.Y.Z.apk --tools /path/to/sdk/build-tools/35.0.0 --notes "What's new"`. The helper checks the APK and signing identity and writes `update.json`. A fork needs its own signing fingerprint and repository URLs.
4. Verify the published asset, then commit and push `android/update.json` to `main`. Update the download links in the READMEs. Android installations use the feed's version code and ignore webOS releases.

## Architecture and checks

- `Catalog.java` parses the original catalogue formats, validates IDs, merges provider search results and checks URLs.
- `Service.java` sends bounded HTTPS requests to the service. The app keeps the session token in memory and sends it only to the API. Artwork and media requests use separate clients. The service receives sign-in codes, search terms and selections. Media hosts receive playback requests and the supplied referrer when applicable.
- `MainActivity.java` and `Ui.java` provide the phone interface, session handling, scrolling rows, provider filters and episode lists. `WatchActivity.java` uses AndroidX Media3 for HLS playback. Device-specific webOS decoder diagnostics and manual subtitle timing offsets are omitted.
- JUnit and Robolectric tests exercise the catalogue, direct Home access, offline retry, search, seasons, player handoff, release selection and download integrity. They use fixtures. The first build downloads test dependencies. A live decoder and physical installation are outside the scope of these tests.
- The screenshots in `previews/` are Android UI renders from the tests using fictional titles and placeholder artwork.

## Credits

Original NM Remote code and artwork are covered by the included [MIT license](LICENSE). The bundled Manrope fonts and their [SIL Open Font License](app/src/main/assets/Manrope-OFL.txt) come from the original project. The app uses [AndroidX Media3](https://github.com/androidx/media) and [RecyclerView](https://developer.android.com/jetpack/androidx/releases/recyclerview) under the Apache License 2.0. Provider names identify catalogue sources. NM Remote is independent of NetMirror and those providers.
