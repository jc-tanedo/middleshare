package dev.middleshare;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

/** Explicit, signed handoff; links never reach an unverified add-on. */
final class VideoAddon {
    static final String CORE_PACKAGE = ShareIdentity.CORE_PACKAGE;
    static final String PACKAGE = ShareIdentity.VIDEO_PACKAGE;
    static final String FAVORITE_PERMISSION = ShareIdentity.FAVORITE_PERMISSION;
    private static final String REPOSITORY = "https://github.com/jc-tanedo/middleshare";
    // Earlier release add-ons can crash while unpacking the native runtime.
    static final int MIN_VERSION = 15;
    static final String DESTINATION = "dev.middleshare.DESTINATION";
    static final String QUALITY = "dev.middleshare.QUALITY";
    static final String FORMAT = "dev.middleshare.FORMAT";
    static final String AUDIO = "dev.middleshare.AUDIO";

    static String downloadsUrl(boolean debug, String version, String... deviceAbis) {
        if (debug) return REPOSITORY + "/actions/workflows/android.yml";
        String abi = "universal";
        for (String candidate : deviceAbis) {
            if ("arm64-v8a".equals(candidate)
                    || "armeabi-v7a".equals(candidate)
                    || "x86_64".equals(candidate)) {
                abi = candidate;
                break;
            }
        }
        return REPOSITORY
                + "/releases/download/v"
                + version
                + "/middleshare-video-"
                + version
                + "-"
                + abi
                + ".apk";
    }

    static boolean available(Context context) {
        try {
            var pm = context.getPackageManager();
            var info = pm.getPackageInfo(PACKAGE, 0);
            var activity =
                    pm.getActivityInfo(
                            new ComponentName(PACKAGE, ShareIdentity.SHARE_ACTIVITY_CLASS), 0);
            return info.getLongVersionCode() >= MIN_VERSION
                    && pm.checkSignatures(context.getPackageName(), PACKAGE)
                            == PackageManager.SIGNATURE_MATCH
                    && activity.enabled
                    && activity.exported
                    && pm.getApplicationInfo(PACKAGE, 0).enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static Intent share(Context context, String link) {
        return new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .setComponent(new ComponentName(PACKAGE, ShareIdentity.SHARE_ACTIVITY_CLASS))
                .putExtra(Intent.EXTRA_TEXT, link)
                .putExtra(
                        QUALITY,
                        Settings.getVideoQuality(context, Settings.videoHost(link)).name());
    }

    static Intent favoriteShare(Context context, String link, ComponentName favorite) {
        Intent intent = share(context, link);
        VideoQuality profile = FavoriteProfile.video(context, favorite);
        if (profile != null
                && !Settings.videoQualityHosts(context).contains(Settings.videoHost(link)))
            intent.putExtra(QUALITY, profile.name());
        return intent.setComponent(
                        new ComponentName(PACKAGE, ShareIdentity.FAVORITE_VIDEO_ACTIVITY_CLASS))
                .putExtra(DESTINATION, favorite.flattenToString());
    }

    private static Uri obtainiumVideoImport() {
        String settings =
                """
{"apkFilterRegEx":"middleshare-video-.*-(arm64-v8a|armeabi-v7a|x86_64)[.]apk$","autoApkFilterByArch":true}""";
        String config =
                String.format(
                        """
{"id":"dev.middleshare.video","url":"%s","author":"jc-tanedo","name":"MiddleShare Video","additionalSettings":%s}""",
                        REPOSITORY, org.json.JSONObject.quote(settings));
        return Uri.parse("obtainium://app/" + Uri.encode(config));
    }

    private static void openDownload(Activity activity, String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(activity, R.string.no_browser, Toast.LENGTH_LONG).show();
        }
    }

    static void prompt(Activity activity, Runnable retry) {
        prompt(activity, retry, BuildConfig.DEBUG, BuildConfig.VERSION_NAME, Build.SUPPORTED_ABIS);
    }

    static void prompt(
            Activity activity,
            Runnable retry,
            boolean debug,
            String version,
            String... deviceAbis) {
        String download = downloadsUrl(debug, version, deviceAbis);
        var dialog =
                Ui.dialog(activity, R.drawable.ic_download).setTitle(R.string.install_video_title);
        if (!debug && !version.contains("-")) {
            dialog.setItems(
                    new CharSequence[] {
                        activity.getText(R.string.install_video_obtainium),
                        activity.getText(R.string.download_device_apk)
                    },
                    (d, which) -> {
                        if (which == 0) {
                            try {
                                activity.startActivity(
                                        new Intent(Intent.ACTION_VIEW, obtainiumVideoImport()));
                                return;
                            } catch (ActivityNotFoundException | SecurityException unavailable) {
                                Toast.makeText(
                                                activity,
                                                R.string.obtainium_unavailable,
                                                Toast.LENGTH_LONG)
                                        .show();
                            }
                        }
                        openDownload(activity, download);
                    });
        } else {
            dialog.setMessage(
                            debug
                                    ? R.string.install_debug_video_hint
                                    : R.string.install_preview_video_hint)
                    .setPositiveButton(
                            debug ? R.string.open_debug_builds : R.string.download_device_apk,
                            (d, which) -> openDownload(activity, download));
        }
        if (retry != null) {
            dialog.setNeutralButton(R.string.try_again, (d, which) -> retry.run());
        }
        dialog.setNegativeButton(
                        R.string.cancel,
                        (d, which) -> {
                            if (retry != null) activity.finish();
                        })
                .show();
    }
}
