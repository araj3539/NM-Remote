<p align="center">
  <img src="docs/banner.svg" width="100%" alt="NM Remote • Native LG webOS TV client">
</p>

<p align="center">
  <a href="https://github.com/araj3539/NM-Remote/releases/latest"><img alt="Download v0.7.2" src="https://img.shields.io/badge/Download-v0.7.2-ef3658?style=for-the-badge&amp;logo=github"></a>
  <a href="docs/INSTALL.md"><img alt="Installation guide for webOS 4.x" src="https://img.shields.io/badge/webOS-4.x-5944a1?style=for-the-badge"></a>
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/License-MIT-283247?style=for-the-badge"></a>
</p>

<p align="center">
  <b><a href="docs/INSTALL.md">Installation guide</a></b> &nbsp; · &nbsp;
  <a href="https://github.com/araj3539/NM-Remote/releases/download/v0.7.2/local.tv.nmremote_0.7.2_arm.ipk">Download ARM IPK</a> &nbsp; · &nbsp;
  <a href="#remote-guide">Remote guide</a> &nbsp; · &nbsp;
  <a href="CHANGELOG.md">Release notes</a>
</p>

**Android phones** · [Download NM Remote 1.0.4 APK](https://github.com/araj3539/NM-Remote/releases/download/android-v1.0.4/NM-Remote-Android-1.0.4.apk) · [Phone setup, in-app updates and source](android/README.md)

**NM Remote for webOS** is an unofficial NetMirror client for rooted LG webOS TVs. Browse with your Magic Remote, search across providers and play compatible video directly on the TV’s hardware decoder.

![Home screen with a featured film, Play and Details actions, and rows of artwork](docs/home.png)

## Get started

This build targets **ARM TVs running webOS 4.x** with an existing Homebrew Channel setup. The reference device is an LG 32LM636BPTB running webOS 4.10.2. Other generations and firmware versions are unverified.

| From your TV | From your computer |
| --- | --- |
| Add the [custom Homebrew repository](docs/INSTALL.md#install-from-homebrew-channel) and select **NM Remote**. | [Download the IPK](https://github.com/araj3539/NM-Remote/releases/download/v0.7.2/local.tv.nmremote_0.7.2_arm.ipk) and follow the [Device Manager instructions](docs/INSTALL.md#install-the-ipk-from-a-computer). |

In **Homebrew Channel → Settings → Repositories → Add repository**, enter the full address below.

~~~text
https://raw.githubusercontent.com/araj3539/NM-Remote/main/apps.json
~~~

If the TV stalls on **Downloading**, use the [temporary local feed](docs/INSTALL.md#use-a-local-feed) to install the same IPK over your home network.

## Made for the remote

**Switch between pointing and buttons.** Hover over a card and press an arrow to continue from that card. The cursor hides immediately. When pointing, the highlight follows the card or key under the cursor, even while a row settles. Small movements while scrolling or typing leave focus on the selected item. Move the remote deliberately to point again.

**Find a title across services.** Search combines Netflix, Prime Video and Disney+ results when available. Other providers depend on the service directory. Press Yellow to filter the results without retyping your query.

**Stay in the player.** Change quality, choose an audio track, adjust subtitle size and timing, or click the timeline. Controls fade during playback and stay visible when paused.

<p align="center"><img src="docs/search.png" width="850" alt="On-screen keyboard with results and service filters"></p>
<p align="center"><sub>Illustrations use fictional titles and locally generated artwork.</sub></p>

## Remote guide

| Button | Browsing | Playing a video |
| --- | --- | --- |
| **OK** | Open the highlighted item | Pause, resume or confirm a menu choice |
| **← →** | Move between cards or keys | Skip about ten seconds or navigate the toolbar |
| **↑ ↓** | Change rows | Show or leave the toolbar |
| 🟢 **Green** | Open Search | Choose audio |
| 🟡 **Yellow** | Reload the catalogue or change search provider | Choose subtitles, size and timing |
| 🔴 **Red** | Switch to manual sign-in from Home | Change quality or reload the picture |
| 🔵 **Blue** | Show interface FPS | Show FPS, decoder drops and seek time |
| **0–9** | Enter digits | Jump to 0–90% |
| **Back** | Return to the previous screen | Close a menu or exit playback |

> [!TIP]
> If the picture looks distorted after a skip, press **Red**, keep the current quality selected and press **OK**. The decoder reloads near the current position.

## Compatibility

The app uses SDL for the interface and the TV’s Starfish decoder and ACB video plane for playback. Home, Movies and Series use the main catalogue. Search queries multiple providers.

- **Supported media** — Clear HLS video on demand with H.264 and ADTS AAC in MPEG-TS. Automatic selection favors up to 720p. Higher compatible qualities can be selected manually.
- **Captions** — Text WebVTT and short playlists with absolute cue times. Complex scripts and caption positioning have limited support.
- **Unsupported media** — Encrypted streams, live channels, byte-range playlists and fragmented MP4. Availability varies by title and service.

<details>
<summary><strong>Build from source on Windows</strong></summary>

Use Windows x64, PowerShell 7, Python 3.10 or newer, curl.exe and tar.exe. Choose a short checkout path and run from the repository root.

~~~powershell
.\build.ps1 -Test
~~~

The first run downloads checksum-pinned dependencies. Desktop checks use local clips and synthetic data. The build checks ARM imports against W18R and W19P reference profiles and writes the IPK and its checksum to `dist/`. Omit `-Test` to skip desktop checks. See the [toolchain notes](toolchain/README.md).

</details>

<details>
<summary><strong>Privacy and sign-in</strong></summary>

The client contacts `tv.imgcdn.kim` for sign-in and catalogue requests. It submits the service’s shared TV code once on startup. If manual verification is required, follow the on-screen instructions. The service and content hosts receive your requests, including searches and media selections.

The app holds session data and media caches in memory. A temporary status file stores diagnostic counters and fixed messages and is removed on normal exit. Never include codes, credentials or signed media URLs in issue reports.

</details>

## Project

Original code is available under the [MIT License](LICENSE). See [third-party notices](THIRD_PARTY.md) for the bundled components.

NM Remote is independent of LG, NetMirror and the listed providers. It includes no catalogue or subscription. Use it only with content you are authorized to access.

[Get help](docs/INSTALL.md#troubleshooting) · [Report an issue](https://github.com/araj3539/NM-Remote/issues) · [View releases](https://github.com/araj3539/NM-Remote/releases)
