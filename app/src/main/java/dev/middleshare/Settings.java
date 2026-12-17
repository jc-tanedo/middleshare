package dev.middleshare;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

final class Settings {
    static final int JPEG_QUALITY = 92;
    static final int MAX_FAVORITES = 4;
    private static final String KEY_FAVORITE_LEGACY = "favorite_app";
    private static final String KEY_FAVORITES = "favorite_apps";
    private static final String HOST_QUALITY_PREFIX = "video_quality_host_";
    private static final String HOST_CLEAN_ONLY_PREFIX = "video_clean_host_";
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

    static boolean isCleanLinkOnly(Context context, String host) {
        return host != null && prefs(context).getBoolean(HOST_CLEAN_ONLY_PREFIX + host, false);
    }

    static String saveSiteQuality(
            Context context, String previousHost, String rawInput, VideoQuality quality) {
        if (quality == null || quality == VideoQuality.CUSTOM) {
            throw new IllegalArgumentException("Site preferences require a preset quality.");
        }
        String host = normalizeAndValidateHost(context, rawInput);
        SharedPreferences.Editor editor = prefs(context).edit();
        if (previousHost != null && !previousHost.equals(host)) {
            editor.remove(HOST_QUALITY_PREFIX + previousHost)
                    .remove(HOST_CLEAN_ONLY_PREFIX + previousHost);
        }
        editor.remove(HOST_CLEAN_ONLY_PREFIX + host)
                .putString(HOST_QUALITY_PREFIX + host, quality.name())
                .apply();
        return host;
    }

    static String saveSiteCleanLinkOnly(
            Context context, String previousHost, String rawInput) {
        String host = normalizeAndValidateHost(context, rawInput);
        SharedPreferences.Editor editor = prefs(context).edit();
        if (previousHost != null && !previousHost.equals(host)) {
            editor.remove(HOST_QUALITY_PREFIX + previousHost)
                    .remove(HOST_CLEAN_ONLY_PREFIX + previousHost);
        }
        editor.remove(HOST_QUALITY_PREFIX + host)
                .putBoolean(HOST_CLEAN_ONLY_PREFIX + host, true)
                .apply();
        return host;
    }

    private static String normalizeAndValidateHost(Context context, String rawInput) {
        String input = rawInput == null ? "" : rawInput.trim();
        String host =
                input.isEmpty()
                        ? null
                        : videoHost(input.contains("://") ? input : "https://" + input);
        if (host == null || host.isBlank() || host.indexOf('.') < 0) {
            throw new IllegalArgumentException(context.getString(R.string.invalid_domain));
        }
        return host;
    }

    static List<String> videoQualityHosts(Context context) {
        Set<String> hosts = new TreeSet<>();
        for (String key : prefs(context).getAll().keySet()) {
            if (key.startsWith(HOST_QUALITY_PREFIX)) {
                hosts.add(key.substring(HOST_QUALITY_PREFIX.length()));
            } else if (key.startsWith(HOST_CLEAN_ONLY_PREFIX)) {
                hosts.add(key.substring(HOST_CLEAN_ONLY_PREFIX.length()));
            }
        }
        return new ArrayList<>(hosts);
    }

    static void clearVideoQuality(Context context, String host) {
        if (host != null) {
            prefs(context)
                    .edit()
                    .remove(HOST_QUALITY_PREFIX + host)
                    .remove(HOST_CLEAN_ONLY_PREFIX + host)
                    .apply();
        }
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

    static boolean isDynamicColorAvailable() {
        return com.google.android.material.color.DynamicColors.isDynamicColorAvailable();
    }

    static boolean isDynamicColor(Context context) {
        return prefs(context).getBoolean("dynamic_color", false);
    }

    static void setDynamicColor(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("dynamic_color", enabled).apply();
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

    static boolean isPreserveAnimatedWebp(Context context) {
        return prefs(context).getBoolean("preserve_animated_webp", true);
    }

    static void setPreserveAnimatedWebp(Context context, boolean preserve) {
        prefs(context).edit().putBoolean("preserve_animated_webp", preserve).apply();
    }

    static ComponentName getFavorite(Context context) {
        List<ComponentName> favorites = getFavorites(context);
        return favorites.isEmpty() ? null : favorites.get(0);
    }

    static List<ComponentName> getFavorites(Context context) {
        SharedPreferences p = prefs(context);
        List<ComponentName> result = new ArrayList<>();
        if (p.contains(KEY_FAVORITES)) {
            String raw = p.getString(KEY_FAVORITES, "[]");
            try {
                org.json.JSONArray array = new org.json.JSONArray(raw);
                for (int i = 0; i < array.length() && result.size() < MAX_FAVORITES; i++) {
                    ComponentName parsed =
                            ComponentName.unflattenFromString(array.optString(i, ""));
                    if (parsed != null && !result.contains(parsed)) result.add(parsed);
                }
                return result;
            } catch (org.json.JSONException ignored) {
                /* Fall back to legacy single-favorite preference if corrupt. */
            }
        }
        String stored = p.getString(KEY_FAVORITE_LEGACY, null);
        if (stored != null) {
            ComponentName legacy = ComponentName.unflattenFromString(stored);
            if (legacy != null) result.add(legacy);
        }
        return result;
    }

    static void setFavorite(Context context, ComponentName target) {
        if (target == null) {
            saveFavorites(context, java.util.Collections.emptyList());
            return;
        }
        List<ComponentName> current = new ArrayList<>(getFavorites(context));
        if (current.isEmpty()) {
            current.add(target);
        } else if (!target.equals(current.get(0))) {
            current.remove(target);
            if (current.isEmpty()) current.add(target);
            else current.set(0, target);
        }
        saveFavorites(context, current);
    }

    static void addFavorite(Context context, ComponentName target) {
        if (target == null) return;
        List<ComponentName> current = new ArrayList<>(getFavorites(context));
        if (current.contains(target) || current.size() >= MAX_FAVORITES) return;
        current.add(target);
        saveFavorites(context, current);
    }

    static void removeFavorite(Context context, ComponentName target) {
        if (target == null) return;
        List<ComponentName> current = new ArrayList<>(getFavorites(context));
        if (current.remove(target)) saveFavorites(context, current);
    }

    static ComponentName resolveFavoriteShortcut(Context context, String shortcutId) {
        List<ComponentName> favorites = getFavorites(context);
        if (favorites.isEmpty()) return null;
        if (shortcutId != null && !shortcutId.isEmpty()) {
            for (ComponentName candidate : favorites) {
                if (shortcutId.equals(FavoriteShortcuts.shortcutIdFor(candidate))) {
                    return candidate;
                }
            }
        }
        return favorites.get(0);
    }

    private static void saveFavorites(Context context, List<ComponentName> favorites) {
        SharedPreferences.Editor editor = prefs(context).edit();
        for (ComponentName previous : getFavorites(context)) {
            if (!favorites.contains(previous)) FavoriteProfile.clear(editor, previous);
        }
        if (favorites.isEmpty()) {
            editor.remove(KEY_FAVORITES).remove(KEY_FAVORITE_LEGACY).apply();
            return;
        }
        org.json.JSONArray array = new org.json.JSONArray();
        for (int i = 0; i < favorites.size() && i < MAX_FAVORITES; i++) {
            array.put(favorites.get(i).flattenToString());
        }
        editor.putString(KEY_FAVORITES, array.toString())
                .putString(KEY_FAVORITE_LEGACY, favorites.get(0).flattenToString())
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

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("conversion", Context.MODE_PRIVATE);
    }
}
