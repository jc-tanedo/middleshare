${prerelease_notice}MiddleShare ${version} adds size-targeted video sharing, local video editing, and per-favorite sharing profiles.

- **Fit a video to a file-size limit.** Set a maximum from 1 to 256 MiB. MiddleShare checks the final size before sharing and preserves the original bytes of an unedited MP4 that already fits.
- **Trim and mute locally.** Share a video from Gallery to **Edit video · MiddleShare**, or select **Trim or fit to size before sharing** when downloading. Preview the selected range and export an MP4 in the video add-on.
- **Set preferences per favorite.** Choose compact photos with metadata stripping for one destination and high-quality photos for another. Favorites can also have their own video presets. Saved site rules take priority for links.

[View screenshots and demos](https://github.com/jc-tanedo/middleshare/blob/v${version}/README.md#video-editing-and-favorite-profiles).

Install **middleshare-${version}.apk** for lightweight, offline image conversion and clean-link sharing.

For local video editing and optional video and audio downloads, also install **middleshare-video-${version}-arm64-v8a.apk** (most modern phones), **armeabi-v7a** (older 32-bit phones), or **x86_64** (compatible emulators/devices). Choose **universal** if unsure; it is much larger. Keep both apps installed, then share video links to the main MiddleShare app.

Update both **MiddleShare** and **MiddleShare Video** to ${version} so UI settings and video handoff stay in sync. Older video add-ons such as 0.8.4 remain rejected. Release installations update in place using the existing signing key. Debug builds install separately and require a matching debug video add-on.

SHA256SUMS lists checksums for every APK. Third-party licenses and source links are available in each app's About page. Source archives for this tag appear below.
