package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.os.Looper;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class VideoQualityActivityTest {
    @Before
    public void setup() {
        shadowOf(RuntimeEnvironment.getApplication())
                .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
    }

    @After
    public void teardown() {
        VideoQualityActivity.setLookupFactoryForTest(null);
    }

    private Intent incoming(VideoQuality quality) {
        return new Intent(RuntimeEnvironment.getApplication(), VideoQualityActivity.class)
                .putExtra(Intent.EXTRA_TEXT, "https://example.org/video")
                .putExtra(VideoAddon.QUALITY, quality.name());
    }

    @Test
    public void presetsDoNotLoadFormatsAndDownloadCarriesChosenPreset() {
        AtomicInteger loads = new AtomicInteger();
        VideoQualityActivity.setLookupFactoryForTest(
                (context, link) -> {
                    loads.incrementAndGet();
                    return new VideoExtractor.FormatLookup(
                            () -> VideoFormat.parse(VideoFormatsTest.METADATA),
                            () -> {},
                            Runnable::run,
                            Runnable::run);
                });
        var controller =
                Robolectric.buildActivity(VideoQualityActivity.class, incoming(VideoQuality.MOBILE))
                        .setup();
        try {
            assertEquals(0, loads.get());
            assertTrue(controller.get().findViewById(R.id.video_download).isEnabled());
            controller.get().findViewById(R.id.video_download).performClick();
            Intent next = shadowOf(controller.get()).getNextStartedActivity();
            assertEquals("MOBILE", next.getStringExtra(VideoAddon.QUALITY));
            assertEquals(VideoDownloadActivity.class.getName(), next.getComponent().getClassName());
            assertFalse(next.hasExtra(VideoAddon.FORMAT));
            controller.get().findViewById(R.id.video_download).performClick();
            assertNull(shadowOf(controller.get()).getNextStartedActivity());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void customLoadsOnlyOnSelectionCachesResultsAndDownloadsExactChoice() {
        AtomicInteger loads = new AtomicInteger();
        VideoQualityActivity.setLookupFactoryForTest(
                (context, link) -> {
                    loads.incrementAndGet();
                    return new VideoExtractor.FormatLookup(
                            () -> VideoFormat.parse(VideoFormatsTest.METADATA),
                            () -> {},
                            Runnable::run,
                            Runnable::run);
                });
        var controller =
                Robolectric.buildActivity(
                                VideoQualityActivity.class, incoming(VideoQuality.STANDARD))
                        .setup();
        try {
            VideoQualityActivity activity = controller.get();
            assertEquals(0, loads.get());
            RadioButton custom = activity.findViewById(R.id.video_custom);
            custom.performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1, loads.get());
            RadioGroup group = (RadioGroup) custom.getParent();
            ((RadioButton) group.getChildAt(0)).performClick();
            custom.performClick();
            assertEquals(1, loads.get());
            Spinner formats = activity.findViewById(R.id.video_formats);
            formats.setSelection(1);
            shadowOf(Looper.getMainLooper()).idle();
            activity.findViewById(R.id.video_download).performClick();
            Intent next = shadowOf(activity).getNextStartedActivity();
            assertEquals("CUSTOM", next.getStringExtra(VideoAddon.QUALITY));
            assertEquals("18", next.getStringExtra(VideoAddon.FORMAT));
            assertFalse(next.getBooleanExtra(VideoAddon.AUDIO, true));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void rotatingDuringCustomLookupRetainsItAndLeavingCustomCancelsIt() {
        AtomicInteger loads = new AtomicInteger();
        AtomicInteger stops = new AtomicInteger();
        List<Runnable> pendingWork = new ArrayList<>();
        VideoQualityActivity.setLookupFactoryForTest(
                (context, link) -> {
                    loads.incrementAndGet();
                    return new VideoExtractor.FormatLookup(
                            () -> VideoFormat.parse(VideoFormatsTest.METADATA),
                            stops::incrementAndGet,
                            pendingWork::add,
                            Runnable::run);
                });
        var controller =
                Robolectric.buildActivity(VideoQualityActivity.class, incoming(VideoQuality.CUSTOM))
                        .setup();
        try {
            assertEquals(1, loads.get());
            assertFalse(controller.get().findViewById(R.id.video_download).isEnabled());
            controller.recreate();
            assertEquals(1, loads.get());
            assertEquals(0, stops.get());
            RadioButton custom = controller.get().findViewById(R.id.video_custom);
            ((RadioButton) ((RadioGroup) custom.getParent()).getChildAt(1)).performClick();
            assertEquals(1, stops.get());
            assertTrue(controller.get().findViewById(R.id.video_download).isEnabled());
        } finally {
            pendingWork.clear();
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void completedLookupAndChosenFormatSurviveRotationWithoutRefetch() {
        AtomicInteger loads = new AtomicInteger();
        VideoQualityActivity.setLookupFactoryForTest(
                (context, link) -> {
                    loads.incrementAndGet();
                    return new VideoExtractor.FormatLookup(
                            () -> VideoFormat.parse(VideoFormatsTest.METADATA),
                            () -> {},
                            Runnable::run,
                            Runnable::run);
                });
        var controller =
                Robolectric.buildActivity(VideoQualityActivity.class, incoming(VideoQuality.CUSTOM))
                        .setup();
        try {
            shadowOf(Looper.getMainLooper()).idle();
            ((Spinner) controller.get().findViewById(R.id.video_formats)).setSelection(1);
            controller.recreate();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1, loads.get());
            controller.get().findViewById(R.id.video_download).performClick();
            assertEquals(
                    "18",
                    shadowOf(controller.get())
                            .getNextStartedActivity()
                            .getStringExtra(VideoAddon.FORMAT));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void specificLookupErrorReachesStatusViewAndCustomCanBeRetried() {
        AtomicInteger loads = new AtomicInteger();
        AtomicBoolean failNext = new AtomicBoolean(true);
        VideoQualityActivity.setLookupFactoryForTest(
                (context, link) -> {
                    loads.incrementAndGet();
                    return new VideoExtractor.FormatLookup(
                            () -> {
                                if (failNext.getAndSet(false))
                                    throw new IOException(
                                            "This video is age-restricted and requires signing"
                                                    + " in.");
                                return VideoFormat.parse(VideoFormatsTest.METADATA);
                            },
                            () -> {},
                            Runnable::run,
                            Runnable::run);
                });
        var controller =
                Robolectric.buildActivity(VideoQualityActivity.class, incoming(VideoQuality.CUSTOM))
                        .setup();
        try {
            TextView status = controller.get().findViewById(R.id.video_format_status);
            assertTrue(status.getText().toString().contains("age-restricted"));
            assertFalse(controller.get().findViewById(R.id.video_download).isEnabled());
            controller.get().findViewById(R.id.video_custom).performClick();
            assertTrue(controller.get().findViewById(R.id.video_download).isEnabled());
            assertEquals(2, loads.get());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void notificationPermissionDenialStillStartsAConfirmedDownload() {
        var app = RuntimeEnvironment.getApplication();
        shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        Settings.clearNotificationPrompted(app);
        var controller =
                Robolectric.buildActivity(VideoQualityActivity.class, incoming(VideoQuality.BEST))
                        .setup();
        try {
            controller.get().findViewById(R.id.video_download).performClick();
            assertEquals(
                    "android.content.pm.action.REQUEST_PERMISSIONS",
                    shadowOf(controller.get()).getNextStartedActivity().getAction());
            assertNull(shadowOf(controller.get()).getNextStartedActivity());
            controller
                    .get()
                    .onRequestPermissionsResult(
                            42,
                            new String[] {android.Manifest.permission.POST_NOTIFICATIONS},
                            new int[] {android.content.pm.PackageManager.PERMISSION_DENIED});
            assertEquals(
                    VideoDownloadActivity.class.getName(),
                    shadowOf(controller.get())
                            .getNextStartedActivity()
                            .getComponent()
                            .getClassName());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void audioOnlyPresetSkipsFormatLookupAndUpdatesDownloadLabel() {
        AtomicInteger loads = new AtomicInteger();
        VideoQualityActivity.setLookupFactoryForTest(
                (context, link) -> {
                    loads.incrementAndGet();
                    return new VideoExtractor.FormatLookup(
                            () -> VideoFormat.parse(VideoFormatsTest.METADATA),
                            () -> {},
                            Runnable::run,
                            Runnable::run);
                });
        var controller =
                Robolectric.buildActivity(VideoQualityActivity.class, incoming(VideoQuality.BEST))
                        .setup();
        try {
            VideoQualityActivity activity = controller.get();
            RadioButton custom = activity.findViewById(R.id.video_custom);
            RadioGroup group = (RadioGroup) custom.getParent();
            RadioButton audioButton = null;
            for (int i = 0; i < group.getChildCount(); i++) {
                RadioButton candidate = (RadioButton) group.getChildAt(i);
                if (candidate.getTag() == VideoQuality.AUDIO) {
                    audioButton = candidate;
                    break;
                }
            }
            assertNotNull(audioButton);
            audioButton.performClick();
            assertEquals(0, loads.get());
            Button download = activity.findViewById(R.id.video_download);
            assertTrue(download.isEnabled());
            assertEquals(activity.getString(R.string.download_audio), download.getText().toString());
            download.performClick();
            Intent next = shadowOf(activity).getNextStartedActivity();
            assertNotNull(next);
            assertEquals("AUDIO", next.getStringExtra(VideoAddon.QUALITY));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void shareCleanLinkButtonDispatchesSanitizedUrlAndFinishes() {
        Intent trackingIntent =
                new Intent(RuntimeEnvironment.getApplication(), VideoQualityActivity.class)
                        .putExtra(Intent.EXTRA_TEXT, "https://youtu.be/abc?si=track&t=42")
                        .putExtra(VideoAddon.QUALITY, VideoQuality.BEST.name());
        var controller =
                Robolectric.buildActivity(VideoQualityActivity.class, trackingIntent).setup();
        try {
            VideoQualityActivity activity = controller.get();
            activity.findViewById(R.id.video_share_clean_link).performClick();
            Intent chooser = shadowOf(activity).getNextStartedActivity();
            assertNotNull(chooser);
            assertEquals(Intent.ACTION_CHOOSER, chooser.getAction());
            Intent inner = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
            assertNotNull(inner);
            assertEquals("https://youtu.be/abc?t=42", inner.getStringExtra(Intent.EXTRA_TEXT));
            assertTrue(activity.isFinishing());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void rememberCheckboxSendsSignedPreferenceBroadcastForPresetsAndCleanLinkOnly() {
        var controller =
                Robolectric.buildActivity(VideoQualityActivity.class, incoming(VideoQuality.MOBILE))
                        .setup();
        try {
            VideoQualityActivity activity = controller.get();
            com.google.android.material.checkbox.MaterialCheckBox remember =
                    activity.findViewById(R.id.video_remember_site);
            assertNotNull(remember);
            assertFalse(remember.isChecked());
            assertTrue(remember.getText().toString().contains("example.org"));

            // Unchecked: no broadcast.
            activity.findViewById(R.id.video_download).performClick();
            assertTrue(shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().isEmpty());
        } finally {
            controller.pause().stop().destroy();
        }

        // Checked + preset -> saves quality preference.
        var presetController =
                Robolectric.buildActivity(VideoQualityActivity.class, incoming(VideoQuality.MOBILE))
                        .setup();
        try {
            VideoQualityActivity activity = presetController.get();
            com.google.android.material.checkbox.MaterialCheckBox remember =
                    activity.findViewById(R.id.video_remember_site);
            remember.setChecked(true);
            activity.findViewById(R.id.video_download).performClick();
            List<Intent> broadcasts =
                    shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents();
            assertEquals(1, broadcasts.size());
            Intent sent = broadcasts.get(0);
            assertEquals(SitePreferenceReceiver.ACTION_SAVE_SITE_PREFERENCE, sent.getAction());
            assertEquals(ShareIdentity.CORE_PACKAGE, sent.getComponent().getPackageName());
            assertEquals("example.org", sent.getStringExtra(SitePreferenceReceiver.EXTRA_HOST));
            assertEquals("MOBILE", sent.getStringExtra(SitePreferenceReceiver.EXTRA_QUALITY));
            assertFalse(sent.getBooleanExtra(SitePreferenceReceiver.EXTRA_CLEAN_ONLY, false));
        } finally {
            presetController.pause().stop().destroy();
            shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().clear();
        }

        // Checked + Share clean link -> saves clean_only preference.
        var cleanController =
                Robolectric.buildActivity(VideoQualityActivity.class, incoming(VideoQuality.BEST))
                        .setup();
        try {
            VideoQualityActivity activity = cleanController.get();
            com.google.android.material.checkbox.MaterialCheckBox remember =
                    activity.findViewById(R.id.video_remember_site);
            remember.setChecked(true);
            activity.findViewById(R.id.video_share_clean_link).performClick();
            List<Intent> broadcasts =
                    shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents();
            assertEquals(1, broadcasts.size());
            Intent sent = broadcasts.get(0);
            assertEquals("example.org", sent.getStringExtra(SitePreferenceReceiver.EXTRA_HOST));
            assertTrue(sent.getBooleanExtra(SitePreferenceReceiver.EXTRA_CLEAN_ONLY, false));
        } finally {
            cleanController.pause().stop().destroy();
            shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().clear();
        }

        // Checked + Custom -> never sends CUSTOM override broadcast.
        VideoQualityActivity.setLookupFactoryForTest(
                (ctx, link) ->
                        new VideoExtractor.FormatLookup(
                                () -> VideoFormat.parse(VideoFormatsTest.METADATA),
                                () -> {},
                                Runnable::run,
                                Runnable::run));
        var customController =
                Robolectric.buildActivity(VideoQualityActivity.class, incoming(VideoQuality.CUSTOM))
                        .setup();
        try {
            shadowOf(Looper.getMainLooper()).idle();
            VideoQualityActivity activity = customController.get();
            com.google.android.material.checkbox.MaterialCheckBox remember =
                    activity.findViewById(R.id.video_remember_site);
            remember.setChecked(true);
            activity.findViewById(R.id.video_download).performClick();
            assertTrue(shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().isEmpty());
        } finally {
            customController.pause().stop().destroy();
        }
    }

    @Test
    public void choosingEditBeforeSharingOpensEditorAfterDownload() {
        try (var screen =
                Robolectric.buildActivity(VideoQualityActivity.class, incoming(VideoQuality.MOBILE))
                        .setup()) {
            screen.get().findViewById(R.id.edit_before_share).performClick();
            screen.get().findViewById(R.id.video_download).performClick();
            Intent transfer = shadowOf(screen.get()).getNextStartedActivity();
            assertTrue(transfer.getBooleanExtra(VideoDownloadActivity.EDIT_BEFORE_SHARE, false));
        }
    }
}
