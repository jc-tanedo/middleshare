package dev.middleshare;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

/**
 * Signature-protected receiver in the core app for saving per-site rules chosen inside the video
 * quality drawer.
 */
public final class SitePreferenceReceiver extends BroadcastReceiver {
    static final String ACTION_SAVE_SITE_PREFERENCE = "dev.middleshare.SAVE_SITE_PREFERENCE";
    static final String EXTRA_HOST = "dev.middleshare.SITE_HOST";
    static final String EXTRA_QUALITY = "dev.middleshare.SITE_QUALITY";
    static final String EXTRA_CLEAN_ONLY = "dev.middleshare.SITE_CLEAN_ONLY";

    static Intent saveQualityIntent(String host, VideoQuality quality) {
        return new Intent(ACTION_SAVE_SITE_PREFERENCE)
                .setComponent(
                        new ComponentName(
                                ShareIdentity.CORE_PACKAGE, SitePreferenceReceiver.class.getName()))
                .putExtra(EXTRA_HOST, host)
                .putExtra(EXTRA_QUALITY, quality == null ? null : quality.name());
    }

    static Intent saveCleanLinkIntent(String host) {
        return new Intent(ACTION_SAVE_SITE_PREFERENCE)
                .setComponent(
                        new ComponentName(
                                ShareIdentity.CORE_PACKAGE, SitePreferenceReceiver.class.getName()))
                .putExtra(EXTRA_HOST, host)
                .putExtra(EXTRA_CLEAN_ONLY, true);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (BuildConfig.VIDEO_TOOLS
                || intent == null
                || !ACTION_SAVE_SITE_PREFERENCE.equals(intent.getAction())) {
            return;
        }
        String rawHost = intent.getStringExtra(EXTRA_HOST);
        try {
            if (intent.getBooleanExtra(EXTRA_CLEAN_ONLY, false)) {
                Settings.saveSiteCleanLinkOnly(context, null, rawHost);
                return;
            }
            String rawQuality = intent.getStringExtra(EXTRA_QUALITY);
            if (rawQuality == null) return;
            VideoQuality quality = VideoQuality.valueOf(rawQuality);
            if (quality == VideoQuality.CUSTOM) return;
            Settings.saveSiteQuality(context, null, rawHost, quality);
        } catch (IllegalArgumentException ignored) {
            /* Ignore invalid host or unknown/custom quality payloads. */
        }
    }
}
