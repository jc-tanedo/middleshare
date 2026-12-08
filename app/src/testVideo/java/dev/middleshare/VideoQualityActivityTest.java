package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.os.Looper;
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
        app.getSharedPreferences("video-notifications", android.content.Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit();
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
}
