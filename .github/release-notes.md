${prerelease_notice}MiddleShare ${version} makes it easier to install and update the optional video helper.

- Add MiddleShare and MiddleShare Video to Obtainium separately using the [README download links](https://github.com/jc-tanedo/middleshare/blob/v${version}/README.md#download). The main link selects the lightweight core APK. The video link filters for device-specific helper builds.
- In the app, choose **Add video helper to Obtainium** or **Download APK for this device**. Direct downloads match the main app’s release and select a compatible architecture, with a universal fallback. If Obtainium is unavailable, the prompt opens the APK download.

Install **middleshare-${version}.apk** for lightweight, offline image conversion and clean-link sharing.

For local video editing and optional video and audio downloads, also install **middleshare-video-${version}-arm64-v8a.apk** (most modern phones), **armeabi-v7a** (older 32-bit phones), or **x86_64** (compatible emulators/devices). Choose **universal** if unsure; it is much larger. Keep both apps installed, then share video links to the main MiddleShare app.

Update both **MiddleShare** and **MiddleShare Video** to ${version} so UI settings and video handoff stay in sync. Older video add-ons such as 0.8.4 remain rejected. Release installations update in place using the existing signing key. Debug builds install separately and require a matching debug video add-on.

SHA256SUMS lists checksums for every APK. Third-party licenses and source links are available in each app's About page. Source archives for this tag appear below.
