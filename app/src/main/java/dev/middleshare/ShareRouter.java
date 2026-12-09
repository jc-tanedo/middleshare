package dev.middleshare;

import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Single-pass share payload parser and provenance-enforced router for all Share Entries.
 */
final class ShareRouter {
    static final int MAX_IMAGES = 20;
    static final int MAX_TEXT_LENGTH = 16_384;
    private static final Pattern URL = Pattern.compile("(?i)https?://[^\\s<>\"']+");

    enum Entry {
        PUBLIC_SHARE,
        CORE_FAVORITE_SHORTCUT,
        PRIVATE_VIDEO_DOWNLOAD,
        SIGNED_FAVORITE_VIDEO
    }

    static final class Payload {
        final List<Uri> images;
        final String videoLink;

        private Payload(List<Uri> images, String videoLink) {
            this.images = images;
            this.videoLink = videoLink;
        }

        static Payload images(List<Uri> images) {
            return new Payload(Collections.unmodifiableList(images), null);
        }

        static Payload video(String videoLink) {
            return new Payload(Collections.emptyList(), videoLink);
        }
    }

    static final class Decision {
        enum Kind {
            IMAGE_CONVERSION,
            CLEAN_LINK,
            ADDON_HANDOFF,
            ADDON_INSTALL_REQUIRED,
            QUALITY_CONFIRMATION,
            VIDEO_TRANSFER,
            ERROR
        }

        final Kind kind;
        final List<Uri> images;
        final String videoLink;
        final String transferId;
        final VideoQuality quality;
        final String formatId;
        final boolean needsAudio;
        final ComponentName destination;
        final boolean notifyMissingFavorite;
        final Intent intent;
        final String error;

        private Decision(
                Kind kind,
                List<Uri> images,
                String videoLink,
                String transferId,
                VideoQuality quality,
                String formatId,
                boolean needsAudio,
                ComponentName destination,
                boolean notifyMissingFavorite,
                Intent intent,
                String error) {
            this.kind = kind;
            this.images = images;
            this.videoLink = videoLink;
            this.transferId = transferId;
            this.quality = quality;
            this.formatId = formatId;
            this.needsAudio = needsAudio;
            this.destination = destination;
            this.notifyMissingFavorite = notifyMissingFavorite;
            this.intent = intent;
            this.error = error;
        }

        static Decision imageConversion(
                List<Uri> images, ComponentName destination, boolean notifyMissingFavorite) {
            return new Decision(
                    Kind.IMAGE_CONVERSION,
                    images,
                    null,
                    null,
                    null,
                    null,
                    false,
                    destination,
                    notifyMissingFavorite,
                    null,
                    null);
        }

        static Decision cleanLink(String cleanedUrl, ComponentName destination) {
            return new Decision(
                    Kind.CLEAN_LINK,
                    Collections.emptyList(),
                    cleanedUrl,
                    null,
                    null,
                    null,
                    false,
                    destination,
                    false,
                    null,
                    null);
        }

        static Decision addonHandoff(String link, Intent handoffIntent) {
            return new Decision(
                    Kind.ADDON_HANDOFF,
                    Collections.emptyList(),
                    link,
                    null,
                    null,
                    null,
                    false,
                    null,
                    false,
                    handoffIntent,
                    null);
        }

        static Decision addonInstallRequired(String link) {
            return new Decision(
                    Kind.ADDON_INSTALL_REQUIRED,
                    Collections.emptyList(),
                    link,
                    null,
                    null,
                    null,
                    false,
                    null,
                    false,
                    null,
                    null);
        }

        static Decision qualityConfirmation(Intent pickerIntent) {
            return new Decision(
                    Kind.QUALITY_CONFIRMATION,
                    Collections.emptyList(),
                    null,
                    null,
                    null,
                    null,
                    false,
                    null,
                    false,
                    pickerIntent,
                    null);
        }

        static Decision resumeTransfer(String transferId) {
            return new Decision(
                    Kind.VIDEO_TRANSFER,
                    Collections.emptyList(),
                    null,
                    transferId,
                    VideoQuality.BEST,
                    null,
                    false,
                    null,
                    false,
                    null,
                    null);
        }

        static Decision startTransfer(
                String link,
                VideoQuality quality,
                String formatId,
                boolean needsAudio,
                ComponentName destination) {
            return new Decision(
                    Kind.VIDEO_TRANSFER,
                    Collections.emptyList(),
                    link,
                    null,
                    quality,
                    formatId,
                    needsAudio,
                    destination,
                    false,
                    null,
                    null);
        }

        static Decision error(String message) {
            return new Decision(
                    Kind.ERROR,
                    Collections.emptyList(),
                    null,
                    null,
                    null,
                    null,
                    false,
                    null,
                    false,
                    null,
                    message);
        }
    }

    private ShareRouter() {}

    @SuppressWarnings("deprecation")
    static Payload parsePayload(Intent intent) throws IOException {
        if (intent == null) {
            throw new IOException("Choose an image in another app and share it to MiddleShare.");
        }
        String action = intent.getAction();
        boolean isSingle = Intent.ACTION_SEND.equals(action);
        boolean isMultiple = Intent.ACTION_SEND_MULTIPLE.equals(action);
        if (!isSingle && !isMultiple) {
            throw new IOException("Choose an image in another app and share it to MiddleShare.");
        }

        // Attachments always take priority over any caption containing a URL.
        ArrayList<Uri> uris = new ArrayList<>();
        if (isSingle) {
            Object extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra != null) addImageUri(uris, extra);
        } else {
            ArrayList<?> streams = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (streams != null) {
                for (Object item : streams) addImageUri(uris, item);
            }
        }
        ClipData clip = intent.getClipData();
        if (uris.isEmpty() && clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri clipUri = clip.getItemAt(i).getUri();
                if (clipUri != null) addImageUri(uris, clipUri);
            }
        }
        if (!uris.isEmpty()) {
            return Payload.images(uris);
        }

        if (isSingle) {
            CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (text == null && clip != null && clip.getItemCount() == 1) {
                text = clip.getItemAt(0).getText();
            }
            if (text != null) {
                return Payload.video(parseVideoLink(text));
            }
        }
        throw new IOException(
                "No image file was shared. Share the image itself, rather than its link.");
    }

    private static void addImageUri(ArrayList<Uri> uris, Object value) throws IOException {
        if (!(value instanceof Uri) || !"content".equals(((Uri) value).getScheme())) {
            throw new IOException("The sending app did not provide a readable image file.");
        }
        if (uris.size() >= MAX_IMAGES) throw new IOException("Share up to 20 images at a time.");
        uris.add((Uri) value);
    }

    static String extractVideoLinkOrNull(CharSequence text) {
        if (text == null) return null;
        try {
            return parseVideoLink(text);
        } catch (IOException ignored) {
            return null;
        }
    }

    static String parseVideoLink(CharSequence text) throws IOException {
        if (text == null) {
            throw new IOException("No video link was found. Share an HTTP or HTTPS link.");
        }
        if (text.length() > MAX_TEXT_LENGTH) {
            throw new IOException("This shared text is too long. Share one video link.");
        }
        Matcher matcher = URL.matcher(text);
        if (!matcher.find()) {
            throw new IOException("No video link was found. Share an HTTP or HTTPS link.");
        }
        String url = matcher.group();
        if (matcher.find()) throw new IOException("Share one video link at a time.");
        while (!url.isEmpty() && ".,!?;:".indexOf(url.charAt(url.length() - 1)) >= 0) {
            url = url.substring(0, url.length() - 1);
        }
        for (String pair : new String[] {"()", "[]", "{}"}) {
            char open = pair.charAt(0), close = pair.charAt(1);
            while (url.endsWith(String.valueOf(close))
                    && count(url, close) > count(url, open)) {
                url = url.substring(0, url.length() - 1);
            }
        }
        try {
            URI uri = new URI(url);
            if (uri.getHost() == null || uri.getRawUserInfo() != null) {
                throw new URISyntaxException(url, "Invalid host");
            }
            return uri.toASCIIString();
        } catch (URISyntaxException e) {
            throw new IOException("This video link is not valid.");
        }
    }

    private static long count(String text, char character) {
        return text.chars().filter(value -> value == character).count();
    }

    static Decision route(Context context, Entry entry, Intent intent, boolean videoToolsEnabled) {
        if (entry == Entry.PRIVATE_VIDEO_DOWNLOAD && intent != null) {
            String transferId = intent.getStringExtra(ShareIdentity.EXTRA_TRANSFER);
            if (transferId != null) return Decision.resumeTransfer(transferId);
        }

        Payload payload;
        try {
            payload = parsePayload(intent);
        } catch (IOException e) {
            return Decision.error(e.getMessage());
        } catch (RuntimeException e) {
            return Decision.error(
                    "The shared payload is invalid. Please try sharing the image or video link"
                            + " again.");
        }

        ComponentName favoriteDestination =
                entry == Entry.CORE_FAVORITE_SHORTCUT
                        ? Settings.resolveFavoriteShortcut(
                                context, intent.getStringExtra(FavoriteShortcuts.EXTRA_SHORTCUT_ID))
                        : null;

        if (payload.videoLink == null) {
            boolean notifyMissing = entry == Entry.CORE_FAVORITE_SHORTCUT && favoriteDestination == null;
            return Decision.imageConversion(payload.images, favoriteDestination, notifyMissing);
        }

        String link = payload.videoLink;
        if (!videoToolsEnabled) {
            String host = Settings.videoHost(link);
            if (Settings.isCleanLinkOnly(context, host)) {
                return Decision.cleanLink(LinkCleaner.clean(link), favoriteDestination);
            }
            if (!VideoAddon.available(context)) return Decision.addonInstallRequired(link);
            Intent handoff;
            if (entry == Entry.CORE_FAVORITE_SHORTCUT && favoriteDestination != null) {
                handoff = VideoAddon.favoriteShare(context, link, favoriteDestination);
            } else {
                handoff = VideoAddon.share(context, link);
            }
            return Decision.addonHandoff(link, handoff);
        }

        VideoQuality quality = VideoQuality.parse(intent.getStringExtra(VideoAddon.QUALITY));
        ComponentName trustedDestination = null;
        if (entry == Entry.PRIVATE_VIDEO_DOWNLOAD || entry == Entry.SIGNED_FAVORITE_VIDEO) {
            String rawDest = intent.getStringExtra(VideoAddon.DESTINATION);
            if (rawDest != null) trustedDestination = ComponentName.unflattenFromString(rawDest);
        }

        boolean confirmed =
                entry == Entry.PRIVATE_VIDEO_DOWNLOAD
                        || (entry == Entry.SIGNED_FAVORITE_VIDEO
                                && quality != VideoQuality.CUSTOM);
        if (!confirmed) {
            Intent picker =
                    new Intent()
                            .setClassName(context, ShareIdentity.VIDEO_QUALITY_ACTIVITY_CLASS)
                            .putExtra(Intent.EXTRA_TEXT, link)
                            .putExtra(VideoAddon.QUALITY, quality.name());
            if (trustedDestination != null) {
                picker.putExtra(VideoAddon.DESTINATION, trustedDestination.flattenToString());
            }
            return Decision.qualityConfirmation(picker);
        }

        String format =
                entry == Entry.PRIVATE_VIDEO_DOWNLOAD
                        ? intent.getStringExtra(VideoAddon.FORMAT)
                        : null;
        boolean needsAudio =
                entry == Entry.PRIVATE_VIDEO_DOWNLOAD
                        && intent.getBooleanExtra(VideoAddon.AUDIO, false);
        return Decision.startTransfer(link, quality, format, needsAudio, trustedDestination);
    }
}
