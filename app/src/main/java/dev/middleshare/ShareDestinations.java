package dev.middleshare;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/** Discovers and validates eligible Destinations as typed, pre-labeled catalog entries. */
final class ShareDestinations {
    static final class DestinationEntry {
        final ComponentName component;
        final String receiverLabel;
        final String appLabel;
        private final ResolveInfo resolveInfo;
        private Drawable icon;

        DestinationEntry(PackageManager pm, ComponentName component, ResolveInfo resolveInfo) {
            this.component = component;
            this.resolveInfo = resolveInfo;
            this.receiverLabel = resolveInfo.loadLabel(pm).toString();
            this.appLabel = resolveInfo.activityInfo.applicationInfo.loadLabel(pm).toString();
        }

        Drawable loadIcon(PackageManager pm) {
            if (icon == null) icon = resolveInfo.loadIcon(pm);
            return icon;
        }

        boolean isStillAllowed(Context context) {
            return receiverAllowed(context, resolveInfo.activityInfo);
        }
    }

    static boolean available(Context context, ComponentName target, Intent payload) {
        if (target == null) return false;
        if (ShareIdentity.isMiddleSharePackage(target.getPackageName())) return false;
        for (ResolveInfo candidate :
                context.getPackageManager()
                        .queryIntentActivities(payload, PackageManager.MATCH_DEFAULT_ONLY)) {
            var activity = candidate.activityInfo;
            if (receiverAllowed(context, activity)
                    && target.equals(new ComponentName(activity.packageName, activity.name)))
                return true;
        }
        return false;
    }

    static boolean receiverAllowed(Context context, ActivityInfo activity) {
        return activity != null
                && activity.name != null
                && activity.packageName != null
                && !ShareIdentity.isMiddleSharePackage(activity.packageName)
                && componentEnabled(context, activity)
                && activity.exported
                && applicationEnabled(context, activity)
                && (activity.permission == null
                        || context.checkSelfPermission(activity.permission)
                                == PackageManager.PERMISSION_GRANTED);
    }

    private static boolean enabled(int setting, boolean manifestDefault) {
        return setting == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                || (setting == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && manifestDefault);
    }

    private static boolean componentEnabled(Context context, ActivityInfo info) {
        try {
            // An enabled alias can still report enabled=false from its manifest. This override
            // is also important when a receiver is disabled after the grid has been opened.
            return enabled(
                    context.getPackageManager()
                            .getComponentEnabledSetting(
                                    new ComponentName(info.packageName, info.name)),
                    info.enabled);
        } catch (IllegalArgumentException missing) {
            return false;
        }
    }

    private static boolean applicationEnabled(Context context, ActivityInfo info) {
        try {
            return enabled(
                    context.getPackageManager().getApplicationEnabledSetting(info.packageName),
                    info.applicationInfo == null || info.applicationInfo.enabled);
        } catch (IllegalArgumentException missing) {
            return false;
        }
    }

    static List<DestinationEntry> catalog(Context context) {
        PackageManager pm = context.getPackageManager();
        var candidates = new LinkedHashMap<ComponentName, DestinationEntry>();
        for (String mime :
                new String[] {
                    "image/*",
                    "image/jpeg",
                    "image/png",
                    "image/webp",
                    "video/*",
                    "video/mp4",
                    "video/webm",
                    "audio/*",
                    "audio/mp4"
                }) {
            for (String action : new String[] {Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE}) {
                if (!mime.startsWith("image/") && Intent.ACTION_SEND_MULTIPLE.equals(action))
                    continue;
                for (boolean content : new boolean[] {false, true}) {
                    Intent query = new Intent(action);
                    if (content)
                        query.setDataAndType(
                                Uri.parse(
                                        "content://"
                                                + context.getPackageName()
                                                + ".files/favorite-preview"),
                                mime);
                    else query.setType(mime);
                    for (ResolveInfo info :
                            pm.queryIntentActivities(query, PackageManager.MATCH_DEFAULT_ONLY)) {
                        if (!receiverAllowed(context, info.activityInfo)) continue;
                        var target =
                                new ComponentName(
                                        info.activityInfo.packageName, info.activityInfo.name);
                        candidates.computeIfAbsent(
                                target, key -> new DestinationEntry(pm, key, info));
                    }
                }
            }
        }
        var apps = new ArrayList<>(candidates.values());
        apps.sort(
                Comparator.comparing(
                                (DestinationEntry entry) -> entry.appLabel,
                                String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(
                                entry -> entry.receiverLabel, String.CASE_INSENSITIVE_ORDER));
        return apps;
    }

    static String label(Context context, ComponentName target) {
        try {
            return context.getPackageManager()
                    .getActivityInfo(target, 0)
                    .loadLabel(context.getPackageManager())
                    .toString();
        } catch (PackageManager.NameNotFoundException ignored) {
            return target.getPackageName();
        }
    }
}
