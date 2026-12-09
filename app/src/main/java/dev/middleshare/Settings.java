package dev.middleshare;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class Settings {
    static final int JPEG_QUALITY = 92;
    private static final String HOST_QUALITY_PREFIX = "video_quality_host_";
    private static final String LEGACY_NOTIFICATION_PREFS = "video-notifications";
    private static final String KEY_NOTIFICATION_PROMPTED = "notification_prompted";

    enum Format {
        JPEG("image/jpeg", ".jpg"),
        PNG("image/png", ".png");
        final String mime;
        final String extension;

        Format(String mime, String extension) {
            this.mime = mime;
            this.extension = extension;
        }
    }

    enum ImageQuality {
        HIGH("High · 92%", JPEG_QUALITY, 0),
        BALANCED("Balanced · 82% · max 2048px", 82, 2048),
        COMPACT("Compact · 72% · max 1280px", 72, 1280);
        final String label;
        final int jpegQuality;
        final int maxDimension;

        ImageQuality(String label, int jpegQuality, int maxDimension) {
            this.label = label;
            this.jpegQuality = jpegQuality;
            this.maxDimension = maxDimension;
        }
    }

    enum Theme {
        SYSTEM,
        LIGHT,
        DARK
    }

    static VideoQuality getVideoQuality(Context context) {
        return VideoQuality.parse(
                prefs(context).getString("video_quality", VideoQuality.BEST.name()));
    }

    static String videoHost(String link) {
        return FacebookUrls.normalizedHost(link);
    }

    static VideoQuality getVideoQuality(Context context, String host) {
        if (host == null) return getVideoQuality(context);
        return VideoQuality.parse(
                prefs(context)
                        .getString(HOST_QUALITY_PREFIX + host, getVideoQuality(context).name()));
    }

    static void setVideoQuality(Context context, String host, VideoQuality quality) {
        if (host == null) return;
        prefs(context).edit().putString(HOST_QUALITY_PREFIX + host, quality.name()).apply();
    }

    static String saveSiteQuality(
            Context context, String previousHost, String rawInput, VideoQuality quality) {
        if (quality == null || quality == VideoQuality.CUSTOM) {
            throw new IllegalArgumentException("Site preferences require a preset quality.");
        }
        String input = rawInput == null ? "" : rawInput.trim();
        String host =
                input.isEmpty()
                        ? null
                        : videoHost(input.contains("://") ? input : "https://" + input);
        if (host == null || host.isBlank() || host.indexOf('.') < 0) {
            throw new IllegalArgumentException(context.getString(R.string.invalid_domain));
        }
        SharedPreferences.Editor editor = prefs(context).edit();
        if (previousHost != null && !previousHost.equals(host)) {
            editor.remove(HOST_QUALITY_PREFIX + previousHost);
        }
        editor.putString(HOST_QUALITY_PREFIX + host, quality.name()).apply();
        return host;
    }

    static List<String> videoQualityHosts(Context context) {
        List<String> hosts = new ArrayList<>();
        for (String key : prefs(context).getAll().keySet()) {
            if (key.startsWith(HOST_QUALITY_PREFIX))
                hosts.add(key.substring(HOST_QUALITY_PREFIX.length()));
        }
        Collections.sort(hosts);
        return hosts;
    }

    static void clearVideoQuality(Context context, String host) {
        if (host != null) prefs(context).edit().remove(HOST_QUALITY_PREFIX + host).apply();
    }

    static void setVideoQuality(Context context, VideoQuality quality) {
        prefs(context).edit().putString("video_quality", quality.name()).apply();
    }

    static Theme getTheme(Context context) {
        try {
            return Theme.valueOf(prefs(context).getString("theme", Theme.SYSTEM.name()));
        } catch (IllegalArgumentException | NullPointerException ignored) {
            return Theme.SYSTEM;
        }
    }

    static void setTheme(Context context, Theme theme) {
        prefs(context).edit().putString("theme", theme.name()).apply();
    }

    static Format getFormat(Context context) {
        String value = prefs(context).getString("format", Format.JPEG.name());
        try {
            return Format.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException ignored) {
            return Format.JPEG;
        }
    }

    static void setFormat(Context context, Format format) {
        prefs(context).edit().putString("format", format.name()).apply();
    }

    static ImageQuality getImageQuality(Context context) {
        String value = prefs(context).getString("image_quality", ImageQuality.HIGH.name());
        try {
            return ImageQuality.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException ignored) {
            return ImageQuality.HIGH;
        }
    }

    static void setImageQuality(Context context, ImageQuality quality) {
        prefs(context).edit().putString("image_quality", quality.name()).apply();
    }

    static boolean isStripMetadata(Context context) {
        return prefs(context).getBoolean("strip_metadata", false);
    }

    static void setStripMetadata(Context context, boolean strip) {
        prefs(context).edit().putBoolean("strip_metadata", strip).apply();
    }

    static ComponentName getFavorite(Context context) {
        String stored = prefs(context).getString("favorite_app", null);
        return stored == null ? null : ComponentName.unflattenFromString(stored);
    }

    static void setFavorite(Context context, ComponentName target) {
        prefs(context)
                .edit()
                .putString("favorite_app", target == null ? null : target.flattenToString())
                .apply();
    }

    static boolean wasNotificationPrompted(Context context) {
        return prefs(context).getBoolean(KEY_NOTIFICATION_PROMPTED, false)
                || context.getSharedPreferences(LEGACY_NOTIFICATION_PREFS, Context.MODE_PRIVATE)
                        .getBoolean("prompted", false);
    }

    static void markNotificationPrompted(Context context) {
        prefs(context).edit().putBoolean(KEY_NOTIFICATION_PROMPTED, true).apply();
    }

    static void clearNotificationPrompted(Context context) {
        prefs(context).edit().remove(KEY_NOTIFICATION_PROMPTED).apply();
        context.getSharedPreferences(LEGACY_NOTIFICATION_PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove("prompted")
                .apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("conversion", Context.MODE_PRIVATE);
    }
}
