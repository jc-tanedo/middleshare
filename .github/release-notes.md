${prerelease_notice}MiddleShare ${version} adds paste-link and clean-URL sharing, HEIC/AVIF conversion, optional EXIF metadata removal with image quality presets, audio-only M4A downloads, Save to device, and richer transfer cards with in-session retry.

- **Paste links & clean URL sharing:** Home-screen **Paste video link** with clipboard pre-fill on tap, plus offline **Share clean link** tracking-parameter removal across the paste dialog, missing-add-on prompt, video quality sheet, and download error sheet.
- **HEIC/AVIF, EXIF removal, image quality & resizing:** Automatic HEIC/AVIF conversion alongside WebP, optional **Strip photo metadata**, **Image quality & size** presets (`High`, `Balanced`, `Compact`), and graceful downscaling within the safe pixel budget.
- **Audio-only downloads & Save to device:** New **Audio only · M4A** preset (`audio/mp4`) and permission-free **Save to device** for converted images (`Pictures/MiddleShare`) and downloaded video/audio (`Movies/MiddleShare`, `Music/MiddleShare`).
- **Richer downloads & one-tap retry:** Transfer cards and notifications display file size, media type, and in-session source host, with one-tap **Try again** retry on errors while keeping source URLs/hosts strictly in memory (never written to disk).

Install **middleshare-${version}.apk** for lightweight, offline image conversion and clean-link sharing.

For optional video and audio downloads, also install **middleshare-video-${version}-arm64-v8a.apk** (most modern phones), **armeabi-v7a** (older 32-bit phones), or **x86_64** (compatible emulators/devices). Choose **universal** if unsure; it is much larger. Keep both apps installed, then share video links to the main MiddleShare app.

Update both **MiddleShare** and **MiddleShare Video** to ${version} so UI settings and video handoff stay in sync. Older video add-ons such as 0.8.4 remain rejected. Release installations update in place using the existing signing key. Debug builds install separately and require a matching debug video add-on.

SHA256SUMS lists checksums for every APK. Third-party licenses and source links are available in each app's About page. Source archives for this tag appear below.
