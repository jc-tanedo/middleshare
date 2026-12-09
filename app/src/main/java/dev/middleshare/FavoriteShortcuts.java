package dev.middleshare;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Publishes user-selected Favorite destinations as Android Direct Share dynamic shortcuts. */
final class FavoriteShortcuts {
    static final String SHARE_CATEGORY = "dev.middleshare.category.FAVORITE_SHARE_TARGET";
    static final String EXTRA_SHORTCUT_ID = "android.intent.extra.shortcut.ID";
    private static final int ICON_SIZE_PX = 108;

    private FavoriteShortcuts() {}

    static String shortcutIdFor(ComponentName component) {
        if (component == null) return "";
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash =
                    digest.digest(component.flattenToString().getBytes(StandardCharsets.UTF_8));
            StringBuilder id = new StringBuilder("fav_");
            for (int i = 0; i < 8; i++) {
                id.append(String.format(Locale.US, "%02x", hash[i] & 0xFF));
            }
            return id.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    static void sync(Context context) {
        if (BuildConfig.VIDEO_TOOLS) return;
        ShortcutManager manager = context.getSystemService(ShortcutManager.class);
        if (manager == null) return;

        List<ComponentName> favorites = Settings.getFavorites(context);
        if (favorites.isEmpty()) {
            try {
                manager.setDynamicShortcuts(Collections.emptyList());
                if (Build.VERSION.SDK_INT >= 30) {
                    List<String> stale = new ArrayList<>();
                    for (ShortcutInfo existing :
                            manager.getShortcuts(
                                    ShortcutManager.FLAG_MATCH_DYNAMIC
                                            | ShortcutManager.FLAG_MATCH_CACHED)) {
                        stale.add(existing.getId());
                    }
                    if (!stale.isEmpty()) manager.removeLongLivedShortcuts(stale);
                }
            } catch (RuntimeException ignored) {
                /* Best-effort shortcut cleanup. */
            }
            return;
        }

        PackageManager pm = context.getPackageManager();
        Map<ComponentName, ShareDestinations.DestinationEntry> byComponent = new HashMap<>();
        for (ShareDestinations.DestinationEntry entry : ShareDestinations.catalog(context)) {
            byComponent.put(entry.component, entry);
        }

        int platformCap = manager.getMaxShortcutCountPerActivity();
        int limit =
                platformCap > 0
                        ? Math.min(Settings.MAX_FAVORITES, platformCap)
                        : Settings.MAX_FAVORITES;

        List<ShortcutInfo> dynamic = new ArrayList<>();
        Set<String> activeIds = new HashSet<>();
        Set<String> categories = Collections.singleton(SHARE_CATEGORY);

        for (ComponentName target : favorites) {
            if (dynamic.size() >= limit) break;
            ShareDestinations.DestinationEntry entry = byComponent.get(target);
            if (entry == null || !entry.isStillAllowed(context)) continue;

            String id = shortcutIdFor(target);
            activeIds.add(id);
            String shortLabel =
                    entry.appLabel.equals(entry.receiverLabel)
                            ? entry.appLabel
                            : entry.appLabel + " · " + entry.receiverLabel;
            ShortcutInfo.Builder builder =
                    new ShortcutInfo.Builder(context, id)
                            .setShortLabel(shortLabel)
                            .setLongLabel(context.getString(R.string.shortcut_send_to, shortLabel))
                            .setIcon(renderIcon(context, entry.loadIcon(pm)))
                            .setCategories(categories)
                            .setRank(dynamic.size())
                            .setIntent(
                                    new Intent(context, FavoriteShareActivity.class)
                                            .setAction(Intent.ACTION_SEND)
                                            .setType("*/*"));
            if (Build.VERSION.SDK_INT >= 29) {
                builder.setLongLived(true);
            }
            dynamic.add(builder.build());
        }

        try {
            manager.setDynamicShortcuts(dynamic);
            if (Build.VERSION.SDK_INT >= 30) {
                List<String> stale = new ArrayList<>();
                for (ShortcutInfo existing :
                        manager.getShortcuts(
                                ShortcutManager.FLAG_MATCH_DYNAMIC
                                        | ShortcutManager.FLAG_MATCH_CACHED)) {
                    if (!activeIds.contains(existing.getId())) {
                        stale.add(existing.getId());
                    }
                }
                if (!stale.isEmpty()) manager.removeLongLivedShortcuts(stale);
            }
        } catch (RuntimeException ignored) {
            /* Best-effort sync on locked profiles or restricted launchers. */
        }
    }

    private static Icon renderIcon(Context context, Drawable drawable) {
        if (drawable == null) {
            return Icon.createWithResource(context, R.drawable.ic_brand_mark);
        }
        try {
            Bitmap bitmap = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, ICON_SIZE_PX, ICON_SIZE_PX);
            drawable.draw(canvas);
            return Icon.createWithBitmap(bitmap);
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return Icon.createWithResource(context, R.drawable.ic_brand_mark);
        }
    }
}
