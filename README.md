<p align="center">
  <img src="docs/assets/icon.svg" width="96" height="96" alt="MiddleShare icon">
</p>
<h1 align="center">MiddleShare</h1>
<p align="center">A little change. A smoother share.</p>
<p align="center">
  <a href="https://github.com/jc-tanedo/middleshare/actions/workflows/android.yml"><img src="https://github.com/jc-tanedo/middleshare/actions/workflows/android.yml/badge.svg" alt="Android build"></a>
  <img src="https://img.shields.io/badge/Android-9%2B-88C0D0" alt="Android 9 or newer">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-81A1C1" alt="GPL 3.0 license"></a>
</p>
<p align="center">
  <a href="#download">Download</a> · <a href="#how-it-works">How it works</a> · <a href="#documentation">Documentation</a>
</p>

MiddleShare sits between Android's share sheet and your destination app. Convert WebP, HEIC, or AVIF images to JPEG or PNG (with optional EXIF stripping and size presets), download video or audio from a supported link, strip tracking parameters, and share or save the resulting file.

- **Small by default.** Native Java, Android image codecs, and Material 3 UI components (shrunk with R8), with no video runtimes in the main app.
- **Video & audio when you need it.** An optional add-on brings yt-dlp and FFmpeg, with video/audio quality presets, per-site preferences, in-session retry, and clean-link fallback.
- **Fits your phone.** Grouped Material 3 settings with progressive disclosure, tonal callouts, swipeable bottom-sheet drawers, edge-to-edge system bars, a Nord-inspired dark theme, a Sage light theme, and optional Android 12+ dynamic wallpaper colors.

## Download

Requires Android 9 or newer. Start with **MiddleShare** and add video tools when you need them.

| Install with Obtainium | Features |
| --- | --- |
| **[Add MiddleShare][obtainium-core]** | Convert images and share clean links offline. |
| [Add MiddleShare Video][obtainium-video] · optional | Download, trim, mute, and fit videos to a size limit. |

<details>
<summary>Download and install the APKs manually</summary>

Get the signed APKs from the [latest release](https://github.com/jc-tanedo/middleshare/releases/latest). Choose `middleshare-VERSION.apk` for the main app. For the optional helper, choose **arm64-v8a** on most phones, **armeabi-v7a** on older 32-bit devices, or **x86_64** on compatible devices and emulators. The larger **universal** build includes all three. Use both APKs from the same release.

Android may ask you to allow installation from your browser or file manager. Each release includes SHA-256 checksums. For older debug installations, see the [debug installation guide](docs/USAGE.md#debug-installations).

</details>

[obtainium-core]: https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22dev.middleshare%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fjc-tanedo%2Fmiddleshare%22%2C%22author%22%3A%22jc-tanedo%22%2C%22name%22%3A%22MiddleShare%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22middleshare-%5B0-9%5D%5B0-9.%5D%2A%5B.%5Dapk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Afalse%7D%22%7D
[obtainium-video]: https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22dev.middleshare.video%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fjc-tanedo%2Fmiddleshare%22%2C%22author%22%3A%22jc-tanedo%22%2C%22name%22%3A%22MiddleShare%20Video%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22middleshare-video-.%2A-%28arm64-v8a%7Carmeabi-v7a%7Cx86_64%29%5B.%5Dapk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D

## How it works

1. Share an image or one supported video link to **MiddleShare**, or tap **Paste video link** on the home screen.
2. WebP, HEIC, and AVIF convert using your saved format, quality preset, metadata-stripping, and **Keep animated WebP moving** preferences. For a video link, choose a quality preset (**Best**, **Mobile**, **Standard**, **Full**, **Audio only**, or **Custom**), optionally check **Remember for `<site>`** to save a preset or **Clean link only** rule, and tap **Download video** / **Download audio**, or tap **Share clean link** to share the URL with tracking parameters removed.
3. Pick the app that should receive the file, or save converted images (`Pictures/MiddleShare`) and downloaded video/audio (`Movies/MiddleShare` / `Music/MiddleShare`) to your device. The video drawer stays open by default. Tap **Minimize** to continue in the background, then tap **Finished** to share or save.

Open MiddleShare to configure up to 4 **Favorite** apps, try or save a converted image, paste a link from your clipboard, pick **JPEG or PNG**, choose **Image quality & size**, toggle **Strip photo metadata** or **Keep animated WebP moving**, set default video/audio quality, manage per-site overrides (including **Clean link only**), expand **How MiddleShare works**, switch themes, or enable **Dynamic colors** on Android 12+. **Custom** loads formats only when selected.

Choose up to 4 **Favorite** apps in settings to enable **MiddleShare Favorite** (primary destination) plus Android Direct Share shortcuts for each saved app. Images go straight to that app after processing; video links use the saved quality (or clean-link-only rule) and destination. Custom video quality still asks you to choose a format.

The main app works offline (including WebP/HEIC/AVIF conversion, animated WebP to GIF, EXIF removal, saving images, and clean-link routing/sharing) and requests no internet permission. Video/audio downloads contact the source site and need the optional add-on. When the add-on is missing, the install prompt offers Obtainium or a direct APK download for your device. You can also choose **Share clean link**.

**Good to know:** animated WebP converts to animated GIF by default when **Keep animated WebP moving** is enabled (falling back to a still image if disabled or past size/frame limits), unmodified static GIF/JPEG/PNG pass through unless resized or metadata-stripped, downloads have a 256 MiB final-file limit, and up to 5 video downloads can be queued (processed sequentially in FIFO order, one downloading at a time). Background downloads use an Android foreground service; completed downloads show file size and (while in memory) source host and a one-tap **Try again** retry on errors, while source URLs and hosts are never saved to disk. Support varies by site; there is no sign-in/cookie flow. See [usage and limits](docs/USAGE.md) for details.

## Video editing and favorite profiles

| From a video link | From Gallery | From a favorite shortcut |
| --- | --- | --- |
| Select **Trim or fit to size before sharing** when downloading. Enter a maximum size in MiB, export, then share the verified file. | Share one video to **Edit video · MiddleShare**. Set the start and end, preview the selection, and optionally mute it before exporting an MP4. | In **Sharing**, open **Profile** for a favorite. Give your chat app compact photos with metadata stripped and a mobile video preset. Other destinations keep their own settings. |
| [Watch the size-target demo](docs/assets/demos/fit-to-size.gif) | [Watch the trim and mute demo](docs/assets/demos/trim-and-mute.gif) | [Watch the profile demo](docs/assets/demos/favorite-profile.gif) |

<p>
  <img src="docs/assets/demos/video-editor.png" width="290" alt="Video editor with a 1.00 to 4.50 second selection, muted audio, and a 1 MiB target">
  <img src="docs/assets/demos/favorite-profile.png" width="290" alt="Chat favorite configured for compact photos with metadata stripping and mobile video downloads">
</p>

The video editor runs locally in the optional add-on. An unedited MP4 that fits passes through byte-for-byte. Existing downloads also have a **Trim or fit to size** action in **View downloads**. [Usage and limits](docs/USAGE.md#editing-and-fitting-videos)

## Documentation

| Guide | Contents |
| --- | --- |
| [Usage and limits](docs/USAGE.md) | Quality presets, supported payloads, privacy, and storage behavior |
| [Development](docs/DEVELOPMENT.md) | Build commands, source layout, formatting, tests, and device checks |
| [Releasing](RELEASING.md) | Signing setup and automated version-tag releases |
| [Third-party software](THIRD_PARTY.md) | Video runtime provenance and attribution |
| [Security](SECURITY.md) | Reporting vulnerabilities and the repository audit |

## Contributing and license

Bug reports and focused pull requests are welcome. Read the [development guide](docs/DEVELOPMENT.md) and [contributor instructions](AGENTS.md) before changing dependencies or bundled code.

MiddleShare is licensed under [GPL-3.0](LICENSE). Both apps include an **About & open-source licenses** page with offline notices and upstream source links.
