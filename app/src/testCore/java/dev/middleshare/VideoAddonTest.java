package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class VideoAddonTest {
    private Context context;

    @Test
    public void downloadMatchesInstalledVersionAndFirstCompatibleAbi() {
        String releases = "https://github.com/jc-tanedo/middleshare/releases/download/";
        assertEquals(
                releases + "v0.12.0/middleshare-video-0.12.0-arm64-v8a.apk",
                VideoAddon.downloadsUrl(false, "0.12.0", "riscv64", "arm64-v8a", "armeabi-v7a"));
        assertEquals(
                releases + "v0.12.0/middleshare-video-0.12.0-armeabi-v7a.apk",
                VideoAddon.downloadsUrl(false, "0.12.0", "armeabi-v7a"));
        assertEquals(
                releases + "v0.12.0-rc.1/middleshare-video-0.12.0-rc.1-x86_64.apk",
                VideoAddon.downloadsUrl(false, "0.12.0-rc.1", "x86_64"));
        assertEquals(
                releases + "v0.12.0/middleshare-video-0.12.0-universal.apk",
                VideoAddon.downloadsUrl(false, "0.12.0", "unknown"));
        assertEquals(
                "https://github.com/jc-tanedo/middleshare/actions/workflows/android.yml",
                VideoAddon.downloadsUrl(true, "0.12.0-rc.1", "arm64-v8a"));
    }

    @Before
    public void setup() throws Exception {
        context = RuntimeEnvironment.getApplication();
        var main =
                context.getPackageManager()
                        .getPackageInfo(
                                context.getPackageName(),
                                PackageManager.GET_SIGNATURES
                                        | PackageManager.GET_PROVIDERS
                                        | PackageManager.GET_ACTIVITIES
                                        | PackageManager.GET_PERMISSIONS);
        main.signatures = new Signature[] {new Signature(new byte[] {1})};
        shadowOf(context.getPackageManager()).installPackage(main);
    }

    private void install(int version, int signature, boolean enabled) {
        install(VideoAddon.PACKAGE, version, signature, enabled);
    }

    private void install(String packageName, int version, int signature, boolean enabled) {
        PackageInfo addon = new PackageInfo();
        addon.packageName = packageName;
        addon.setLongVersionCode(version);
        addon.signatures = new Signature[] {new Signature(new byte[] {(byte) signature})};
        addon.applicationInfo = new ApplicationInfo();
        addon.applicationInfo.packageName = addon.packageName;
        addon.applicationInfo.enabled = enabled;
        ActivityInfo activity = new ActivityInfo();
        activity.name = ShareActivity.class.getName();
        activity.packageName = addon.packageName;
        activity.applicationInfo = addon.applicationInfo;
        activity.enabled = true;
        activity.exported = true;
        addon.activities = new ActivityInfo[] {activity};
        shadowOf(context.getPackageManager()).installPackage(addon);
    }

    @Test
    public void debugPairHasIsolatedPackagesProviderAndFavoritePermission() throws Exception {
        assertEquals("dev.middleshare.debug", context.getPackageName());
        assertEquals("dev.middleshare.video.debug", VideoAddon.PACKAGE);
        assertEquals(
                "dev.middleshare.debug.permission.SHARE_FAVORITE", VideoAddon.FAVORITE_PERMISSION);
        var provider =
                context.getPackageManager()
                        .getProviderInfo(
                                new android.content.ComponentName(context, ShareProvider.class), 0);
        assertEquals("dev.middleshare.debug.files", provider.authority);
        install("dev.middleshare.video", VideoAddon.MIN_VERSION, 1, true);
        assertFalse(VideoAddon.available(context));
        install(VideoAddon.MIN_VERSION, 1, true);
        assertTrue(VideoAddon.available(context));
    }

    @Test
    public void missingOldUntrustedAndDisabledAddonsAreRejected() {
        assertFalse(VideoAddon.available(context));
        install(VideoAddon.MIN_VERSION, 2, true);
        assertFalse(VideoAddon.available(context));
        install(VideoAddon.MIN_VERSION - 1, 1, true);
        assertFalse(VideoAddon.available(context));
        install(VideoAddon.MIN_VERSION, 1, false);
        assertFalse(VideoAddon.available(context));
        install(VideoAddon.MIN_VERSION, 1, true);
        assertTrue(VideoAddon.available(context));
    }

    @Test
    public void installedAddonReceivesOnlyTheParsedLinkAndMainFinishes() {
        install(VideoAddon.MIN_VERSION, 1, true);
        Settings.setVideoQuality(context, VideoQuality.MOBILE);
        Intent incoming =
                new Intent(context, ShareActivity.class)
                        .setAction(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "Watch https://example.org/video")
                        .putExtra("untrusted-extra", "never forward");
        var controller = Robolectric.buildActivity(ShareActivity.class, incoming).setup();
        try {
            var outgoing = shadowOf(controller.get()).getNextStartedActivity();
            assertNotNull(outgoing);
            assertEquals(VideoAddon.PACKAGE, outgoing.getComponent().getPackageName());
            assertEquals(ShareActivity.class.getName(), outgoing.getComponent().getClassName());
            assertEquals("https://example.org/video", outgoing.getStringExtra(Intent.EXTRA_TEXT));
            assertFalse(outgoing.hasExtra("untrusted-extra"));
            assertEquals("MOBILE", outgoing.getStringExtra(VideoAddon.QUALITY));
            assertTrue(controller.get().isFinishing());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void missingAddonOffersReleasesAndRetryAfterInstallation() {
        Intent incoming =
                new Intent(context, ShareActivity.class)
                        .setAction(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video");
        var controller = Robolectric.buildActivity(ShareActivity.class, incoming).setup();
        try {
            assertNull(shadowOf(controller.get()).getNextStartedActivity());
            var dialog = (androidx.appcompat.app.AlertDialog) ShadowDialog.getLatestDialog();
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
            shadowOf(android.os.Looper.getMainLooper()).idle();
            var releases = shadowOf(controller.get()).getNextStartedActivity();
            assertEquals(Intent.ACTION_VIEW, releases.getAction());
            assertEquals(
                    "https://github.com/jc-tanedo/middleshare/actions/workflows/android.yml",
                    releases.getDataString());
            install(VideoAddon.MIN_VERSION, 1, true);
            controller.get().findViewById(R.id.video_retry).performClick();
            assertEquals(
                    VideoAddon.PACKAGE,
                    shadowOf(controller.get())
                            .getNextStartedActivity()
                            .getComponent()
                            .getPackageName());
            assertTrue(controller.get().isFinishing());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void stablePromptOpensFilteredVideoImportOrPinnedDeviceApk() throws Exception {
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = screen.get();
            for (int choice = 0; choice < 2; choice++) {
                VideoAddon.prompt(activity, null, false, "0.12.0", "armeabi-v7a");
                var dialog = (androidx.appcompat.app.AlertDialog) ShadowDialog.getLatestDialog();
                var list = dialog.getListView();
                assertEquals(2, list.getCount());
                list.performItemClick(null, choice, choice);
                Intent intent = shadowOf(activity).getNextStartedActivity();
                assertEquals(Intent.ACTION_VIEW, intent.getAction());
                if (choice == 0) {
                    assertEquals("obtainium", intent.getScheme());
                    assertEquals("app", intent.getData().getHost());
                    var config = new org.json.JSONObject(intent.getData().getLastPathSegment());
                    assertEquals("dev.middleshare.video", config.getString("id"));
                    assertEquals(
                            "https://github.com/jc-tanedo/middleshare", config.getString("url"));
                    var settings = new org.json.JSONObject(config.getString("additionalSettings"));
                    assertTrue(settings.getBoolean("autoApkFilterByArch"));
                    var pattern =
                            java.util.regex.Pattern.compile(settings.getString("apkFilterRegEx"));
                    assertTrue(pattern.matcher("middleshare-video-0.12.0-arm64-v8a.apk").find());
                    assertFalse(pattern.matcher("middleshare-video-0.12.0-universal.apk").find());
                    assertFalse(pattern.matcher("middleshare-0.12.0.apk").find());
                } else {
                    assertEquals(
                            "https://github.com/jc-tanedo/middleshare/releases/download/v0.12.0/middleshare-video-0.12.0-armeabi-v7a.apk",
                            intent.getDataString());
                }
            }
        }
    }

    @Test
    public void missingObtainiumFallsBackToMatchingApkInBrowser() {
        String url =
                "https://github.com/jc-tanedo/middleshare/releases/download/v0.12.0/middleshare-video-0.12.0-x86_64.apk";
        var browser = new android.content.pm.ResolveInfo();
        browser.activityInfo = new ActivityInfo();
        browser.activityInfo.packageName = "example.browser";
        browser.activityInfo.name = "example.browser.Browser";
        browser.activityInfo.applicationInfo = new ApplicationInfo();
        shadowOf(context.getPackageManager())
                .addResolveInfoForIntent(
                        new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)), browser);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            shadowOf(activity.getApplication()).checkActivities(true);
            VideoAddon.prompt(activity, null, false, "0.12.0", "x86_64");
            var dialog = (androidx.appcompat.app.AlertDialog) ShadowDialog.getLatestDialog();
            dialog.getListView().performItemClick(null, 0, 0);
            assertEquals(url, shadowOf(activity).getNextStartedActivity().getDataString());
        }
    }

    @Test
    public void missingAddonOffersCleanLinkFallbackWithoutInstallingAddon() {
        Intent incoming =
                new Intent(context, ShareActivity.class)
                        .setAction(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://youtu.be/abc?si=track&t=42");
        var controller = Robolectric.buildActivity(ShareActivity.class, incoming).setup();
        try {
            var clean = controller.get().findViewById(R.id.share_clean_link);
            assertNotNull(clean);
            clean.performClick();
            Intent chooser = shadowOf(controller.get()).getNextStartedActivity();
            assertNotNull(chooser);
            assertEquals(Intent.ACTION_CHOOSER, chooser.getAction());
            Intent inner = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
            assertNotNull(inner);
            assertEquals("https://youtu.be/abc?t=42", inner.getStringExtra(Intent.EXTRA_TEXT));
            assertTrue(controller.get().isFinishing());
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
