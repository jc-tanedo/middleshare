# Usage and limits

- **Images:** Share an image attachment → MiddleShare → your destination app. Converts WebP, HEIC, and AVIF (using Android’s built-in codecs; AVIF requires Android 12+ / device codec support) to JPEG or PNG, and converts animated WebP to animated GIF offline by default when **Keep animated WebP moving** is enabled. Choose **JPEG** (white background for transparency) or **PNG** (preserves transparency), select **Image quality & size** (**High · 92%**, **Balanced · 82% · max 2048px**, or **Compact · 72% · max 1280px**), and optionally toggle **Strip photo metadata** to re-encode JPEGs and PNGs without camera/location EXIF tags or disable **Keep animated WebP moving** to flatten animations to a still image. Unmodified static GIFs and non-resized/unstripped formats pass through byte-for-byte. Batches support up to 20 images.
- **Video links & clean URLs:** Share one HTTP/HTTPS link as text — or tap **Paste video link** on the home screen (which pre-fills a clipboard URL when tapped) → wait for the download → choose the receiving app or save to device. Captions containing one link work. Image attachments take precedence over caption links. **Share clean link** (available in the paste dialog, missing-add-on prompt, quality sheet, and download error sheet) removes common tracking parameters (`utm_*`, `fbclid`, `igshid`, `si`, `mibextid`, and host-specific tracking parameters) offline while keeping functional parameters (`v`, timestamp `t`, playlists, fragments). Domains configured with a **Clean link only** rule are cleaned and forwarded directly by the offline core app without launching the video add-on. Raw shared links still go to yt-dlp unmodified unless you pick **Share clean link** or set a **Clean link only** site rule.
- **Save to device:** Tap **Save converted image** on the home screen, or **Save to device** in **View downloads** or the **Finished** notification, to save processed images to `Pictures/MiddleShare`, videos to `Movies/MiddleShare`, and audio to `Music/MiddleShare` on Android 10+ (or via the system document picker on Android 9).
- **Appearance:** Uses the device theme by default, including automatic light/dark changes. Dark uses a Nord-inspired slate and frost palette; Light keeps the softer neutral palette. Choose **Light** or **Dark** to override it.
- **Settings:** Built with Material 3 (`Theme.Material3.DayNight.NoActionBar`), organizing settings into four grouped sections (**Sharing**, **Media defaults**, **Video add-on**, and **App & info**) with progressive disclosure for site overrides and help details. **Site preferences** opens a list where you can add, edit, or remove host overrides.
- **Icon:** Original share-node M artwork, with a dotted split, adaptive launcher masks, and Android 13+ monochrome themed-icon support.
- **Try an image:** The home screen can open the system document picker to convert and share or save directly.

The optional video add-on contains yt-dlp with Python, QuickJS, and FFmpeg. The main APK contains none of these runtimes. The video runtimes initialize for link downloads and local exports that require encoding. Best leaves format selection to yt-dlp. Mobile and Standard cap the resolution at 480p and 1080p; Full has no resolution cap. Separate streams are merged without re-encoding. WebM or MKV may be used when an MP4-compatible source is unavailable. No conversion server is used. Link downloads contact the original site and consume your internet connection; image conversion stays local.

## Editing and fitting videos

- **From Gallery**, share one readable video attachment to **Edit video · MiddleShare** in the video add-on.
- **From a link**, check **Trim or fit to size before sharing** in the download sheet. When the transfer finishes, the editor opens while the drawer is visible. After minimizing, open the finished transfer to edit it. You can also edit a ready video from **View downloads**.
- Move **Start** and **End**, tap **Preview selection**, and optionally select **Mute audio**. Enter a whole-number maximum of **1–256 MiB** (default **10**). Tap **Export MP4**, then **Share MP4**. Cancel closes the editor. The original remains available.
- A full-length, unmuted MP4 within the limit keeps its original bytes. Other selections encode locally as H.264 MP4 with AAC audio when present and enabled. Encoding accounts for the selected duration and reserves space for audio and container overhead. The actual byte count must fit before sharing. For a very long clip and small target, shorten the selection or increase the limit.
- Local input is limited to 256 MiB and encoding to ten minutes. Keep the editor open while exporting. Preview support depends on the device decoder.

## Video quality

Choose the default or add per-domain overrides in the main app’s **Video links** settings (`Best`, `Mobile`, `Standard`, `Full`, `Audio only`, or `Clean link only`). Sharing a link opens a compact bottom drawer where you can change quality for that download and optionally check **Remember for `<site>`** to save your chosen preset when downloading (or save a **Clean link only** rule when tapping **Share clean link**; **Custom** format IDs are never saved). A saved host preference overrides the global default for links from that host; **Clean link only** hosts bypass the add-on completely and stay offline in the core app.

| Quality | Selection |
| --- | --- |
| Mobile | Best available video up to 480p; smaller downloads |
| Best (default) | Let yt-dlp choose its default format without extra format sorting |
| Standard | Best available video up to 1080p |
| Full | Best available resolution; potentially much larger |
| Audio only · M4A | Best available audio converted/extracted to M4A (`audio/mp4`) |
| Custom | Fetch this link’s formats on demand, then choose an exact video format |

Presets start without a separate format-list lookup. Merely opening settings or the quality drawer with a preset selected never requests format metadata. Selecting **Custom** performs a cancellable metadata lookup (60-second deadline), then shows resolution, container, codec, frame rate, and known/estimated size. Video-only formats are paired with available audio. Sizes for these formats exclude added audio. DRM, audio-only, and storyboard formats are excluded.

A Custom default prompts for a new choice on each shared link. Exact format IDs are specific to that link and are never saved in preferences. Results are reused within the share, including across rotation; leaving Custom cancels an unfinished lookup. If loading fails, tap Custom again to retry or use a preset. Resolution caps apply when the source reports dimensions; sources with unknown resolution may pass through. All choices retain the 256 MiB final-file, temporary-storage, and download-time limits below. Full is not an unlimited file-size setting.

Use matching main/add-on APKs from release 0.8.5 or later. The main app rejects older add-ons, including 0.8.4, which can crash while unpacking the video tools. Update MiddleShare Video as well as the main app to receive this fix.

## Background downloads

After **Download video**, the progress drawer stays open while an Android foreground service owns the download. When it finishes with the drawer visible, Android’s native share sheet opens with the finished file. There is no separate destination picker or advance target selection.

Tap **Minimize** to close the drawer and let the download continue. An ongoing notification shows progress and **Cancel**. When complete, it becomes **Finished**: tap it or its **Share** action to open Android’s native share sheet. The receiving app and conversation are selected there. Completion in the background never launches another app over what you are doing.

On Android 13+, the video add-on asks for notification permission. If you decline or disable the channel, the drawer still works; minimized files remain reachable through **View downloads** on the add-on home screen. That screen also links to notification settings.

Opening the native share sheet retains the finished download and its notification so you can retry after canceling. Selecting a share target clears the notification and pending record; the cached file remains readable by the receiving app. Direct favorite handoff also clears its notification. Use **Discard** when you no longer need a pending file. MiddleShare cannot observe the final Send action inside another app. Files and completed records expire after 24 hours, and Android may evict cached files sooner.

Ready-file metadata and the optional favorites are saved privately without the source URL or source host. Download cards and notifications show the formatted file size, media type, and—only while kept in memory during the current session—the source host and a one-tap **Try again** button if a download fails. After process loss or reboot, source URLs are no longer in memory, so both interrupted active downloads and previously queued transfers recover as interrupted and require sharing the link again; there is no automatic restart or resumable disk-backed download queue. Android may allow users to dismiss ongoing notifications; pending work remains accessible in **View downloads**.

## Favorite share shortcut

In the main app, choose up to 4 **Favorite** apps. The adaptive icon grid shows each receiver’s label and its owning app name. It includes image/video/text receivers that accept content URIs, exact media types, and image batches; MiddleShare itself is excluded. A batch-only favorite falls back to the native share sheet for single-file shares. Android’s current enabled state is respected for apps that dynamically switch share aliases. You can change the primary favorite, add up to 3 extra destinations, remove individual extras, or clear all favorites at any time.

Saved destinations are published via Android `ShortcutManager` as Direct Share dynamic shortcuts on your launcher/share sheet, alongside the static **MiddleShare Favorite** entry for the primary favorite. Share to a Direct Share shortcut (or **MiddleShare Favorite**) to process images or route links/clean URLs directly to that saved app without another destination picker; unknown or unrecognized shortcut IDs safely fall back to the primary favorite. Video links use the configured site's quality (or global fallback) and saved destination automatically; Custom still opens the per-link format picker. The drawer stays open by default; minimized video downloads finish through the notification as above. If no favorite is set, the shortcut uses the ordinary share flow. If a favorite cannot receive a particular image/batch/video format, choose another compatible receiver.

Open **Profile** beside a favorite to choose its image settings and link quality. **Use media defaults** follows the current global image settings. **Compact · strip photo metadata** selects the Compact size preset and enables metadata stripping for photos. **High quality · keep original dimensions** uses the High preset and respects global metadata stripping and decoding safety limits. Existing animated-image handling still applies. For links, an explicit site rule takes priority, followed by the favorite's video preset, then the global default. Removing a favorite clears its profile.

Saved favorites are local app/activity preferences. Sender-supplied destination extras are ignored by public receivers. The main app passes its selected favorite to the video add-on through a signature-permission-protected activity and receives in-sheet site-rule saves back through a signature-permission-protected receiver; use APKs from the same signed release.

## Download behavior

- Downloads one video; playlist links are limited to their first entry. Live/upcoming streams are excluded.
- Shows progress and supports cancellation. Video downloads run sequentially in FIFO order: up to 5 active/queued downloads can wait (one downloading at a time, with queued transfers promoting automatically when the active one finishes or is cancelled), alongside up to 20 completed/interrupted records waiting for handoff or discard. Queued transfers can be cancelled individually from their notification or **View downloads**.
- A `dataSync` foreground service and bounded CPU wake lock keep a download independent of the drawer. Android 15 foreground-service timeouts are handled as interruptions. A foreground service does not make the process immune to force stops or system termination.
- Maximum final video: 256 MiB. Temporary files are monitored with a 768 MiB cap and a 10-minute deadline. Network retries and socket waits are bounded. At least 512 MiB of allocatable storage is required before starting. yt-dlp skips sources known to exceed its size limit; the final output is checked again.
- Cancelling or failing removes partial files. Successful outputs live in private cache and are pruned on the next share after 24 hours. Android may evict cached files earlier. Old interrupted download directories are pruned as well.
- Read-only content URIs, MIME types, filenames, sizes, `EXTRA_STREAM`, and `ClipData` read grants let receiving apps read the files. MiddleShare excludes itself from the outgoing chooser.

WebP, HEIC, and AVIF are detected from file headers rather than the supplied MIME type or extension. When **Keep animated WebP moving** is enabled (default), animated WebP files are decoded offline frame by frame and encoded to animated GIF (`640 px` longest edge cap, or `480 px` when **Image quality & size** is **Compact**, with limits of `150` frames, `4 million` canvas pixels, and `24 MiB` output); disabled toggles or out-of-bounds animations fall back to a still JPEG/PNG image. Decoding applies supported orientation and sRGB conversion; **Strip photo metadata** omits EXIF tags when re-encoding. Images have a 64 MiB input limit, a 256 million pixel source guard, and a decoding pixel budget of the smaller of 16 million pixels and `maxHeapBytes / 16`; images exceeding the preset longest-edge limit or decoding budget are proportionally downscaled to fit safely.

Some links require sign-in or site-specific access, or may stop working when a site changes. This app does not provide a login/cookie flow. Image URLs are not downloaded as images by the video processor. Updated extractors ship in new app builds; see [THIRD_PARTY.md](../THIRD_PARTY.md) for the pinned yt-dlp release and checksum.

## Debug installations

Debug APKs have separate `.debug` application IDs and Debug launcher/share labels. Install both debug APKs together; they do not use or replace a release installation. Settings and favorites are separate. The debug main app requires the matching debug add-on, signed with the same debug certificate.
