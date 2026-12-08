${prerelease_notice}MiddleShare ${version} upgrades the interface to Material 3 with grouped settings, improves cookie-free Facebook Reel compatibility, and deepens the internal architecture.

- **Material 3 UI & grouped settings:** Redesigned across Sage Light and Nord Dark themes, organizing settings into **Sharing**, **Media defaults**, **Video add-on**, and **App & info** with progressive disclosure, a determinate download progress bar, and destination badges.
- **Facebook Reel compatibility & yt-dlp update:** Added URL canonicalization, unified `facebook.com` site preferences, bounded cookie-free redirect resolution for `/share/r/`, `/share/v/`, and `fb.watch/`, progressive `sd`/`hd` format selection, clearer error messages, and updated bundled `yt-dlp` to `2026.12.06`.
- **Architecture & reliability:** Consolidated media cache handling, background transfer coordination, share routing, outgoing dispatch, settings validation, and CI release/retention tooling with expanded unit test coverage.

Install **middleshare-${version}.apk** for lightweight, offline image conversion.

For optional video downloads, also install **middleshare-video-${version}-arm64-v8a.apk** (most modern phones), **armeabi-v7a** (older 32-bit phones), or **x86_64** (compatible emulators/devices). Choose **universal** if unsure; it is much larger. Keep both apps installed, then share video links to the main MiddleShare app.

Update both **MiddleShare** and **MiddleShare Video** to ${version} so UI themes and video handoff stay in sync. Older video add-ons such as 0.8.4 remain rejected. Release installations update in place using the existing signing key. Debug builds install separately and require a matching debug video add-on.

SHA256SUMS lists checksums for every APK. Third-party licenses and source links are available in each app's About page. Source archives for this tag appear below.
