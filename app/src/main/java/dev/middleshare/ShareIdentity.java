package dev.middleshare;

import android.content.ComponentName;
import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/** Canonical package identities and Share Entry components for MiddleShare core and add-on. */
final class ShareIdentity {
    static final String CORE_PACKAGE = "dev.middleshare" + (BuildConfig.DEBUG ? ".debug" : "");
    static final String VIDEO_PACKAGE = "dev.middleshare.video" + (BuildConfig.DEBUG ? ".debug" : "");
    static final String FAVORITE_PERMISSION = CORE_PACKAGE + ".permission.SHARE_FAVORITE";
    static final String EXTRA_TRANSFER = "dev.middleshare.TRANSFER";

    static final String SHARE_ACTIVITY_CLASS = "dev.middleshare.ShareActivity";
    static final String FAVORITE_SHARE_ACTIVITY_CLASS = "dev.middleshare.FavoriteShareActivity";
    static final String FAVORITE_VIDEO_ACTIVITY_CLASS = "dev.middleshare.FavoriteVideoActivity";
    static final String VIDEO_QUALITY_ACTIVITY_CLASS = "dev.middleshare.VideoQualityActivity";
    static final String VIDEO_TRANSFERS_ACTIVITY_CLASS = "dev.middleshare.VideoTransfersActivity";

    private ShareIdentity() {}

    static boolean isMiddleSharePackage(String packageName) {
        return "dev.middleshare".equals(packageName)
                || "dev.middleshare.video".equals(packageName)
                || "dev.middleshare.debug".equals(packageName)
                || "dev.middleshare.video.debug".equals(packageName);
    }

    static ComponentName[] selfShareEntries(Context context) {
        String pkg = context.getPackageName();
        List<ComponentName> entries = new ArrayList<>(2);
        entries.add(new ComponentName(pkg, SHARE_ACTIVITY_CLASS));
        entries.add(
                new ComponentName(
                        pkg,
                        BuildConfig.VIDEO_TOOLS
                                ? FAVORITE_VIDEO_ACTIVITY_CLASS
                                : FAVORITE_SHARE_ACTIVITY_CLASS));
        return entries.toArray(new ComponentName[0]);
    }
}
