package dev.middleshare;

import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VideoUiPreviewTest {
    private Context app;
    private File storeDir;

    @Before
    public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        Settings.setTheme(app, Settings.Theme.LIGHT);
        Settings.setDynamicColor(app, false);
        shadowOf(RuntimeEnvironment.getApplication())
                .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        storeDir =
                Files.createTempDirectory(app.getNoBackupFilesDir().toPath(), "video-preview-")
                        .toFile();
    }

    @After
    public void tearDown() {
        VideoQualityActivity.setLookupFactoryForTest(null);
        TransferCoordinator.resetSharedForTests();
        MediaCache.deleteTree(storeDir);
    }

    @Test
    public void renderVideoDrawersAndTransfersScreens() throws Exception {
        Settings.setTheme(app, Settings.Theme.LIGHT);
        Intent qualityIntent =
                new Intent(app, VideoQualityActivity.class)
                        .putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/watch?v=dQw4w9WgXcQ")
                        .putExtra(VideoAddon.QUALITY, VideoQuality.MOBILE.name());
        try (var qualityLight =
                Robolectric.buildActivity(VideoQualityActivity.class, qualityIntent).setup()) {
            UiPreviewCapture.captureSheet(
                    qualityLight.get(), "11_drawer_video_quality_light.png");
        }

        Settings.setTheme(app, Settings.Theme.DARK);
        VideoQualityActivity.setLookupFactoryForTest(
                (ctx, link) ->
                        new VideoExtractor.FormatLookup(
                                () -> {
                                    throw new IOException(
                                            "This video is age-restricted and requires signing in.");
                                },
                                () -> {},
                                Runnable::run,
                                Runnable::run));
        Intent customErrorIntent =
                new Intent(app, VideoQualityActivity.class)
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video/123")
                        .putExtra(VideoAddon.QUALITY, VideoQuality.CUSTOM.name());
        try (var qualityErrorDark =
                Robolectric.buildActivity(VideoQualityActivity.class, customErrorIntent).setup()) {
            UiPreviewCapture.captureSheet(
                    qualityErrorDark.get(), "12_drawer_video_quality_error_dark.png");
        } finally {
            VideoQualityActivity.setLookupFactoryForTest(null);
        }

        renderActiveDownloadAndTransfers();
    }

    private void renderActiveDownloadAndTransfers() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        VideoExtractor.Runtime holdingRuntime =
                new VideoExtractor.Runtime() {
                    @Override
                    public void init() {}

                    @Override
                    public void download(
                            VideoExtractor.DownloadSpec spec,
                            String processId,
                            VideoExtractor.ProgressListener progress)
                            throws Exception {
                        progress.onProgress(VideoExtractor.Stage.DOWNLOADING, 45);
                        gate.await();
                    }

                    @Override
                    public String inspectFormats(String url, String processId) {
                        return "{}";
                    }

                    @Override
                    public void cancel(String processId) {
                        gate.countDown();
                    }
                };
        TransferCoordinator asyncCoord = coordinator(holdingRuntime, worker);
        TransferCoordinator.setSharedForTests(asyncCoord);
        ComponentName destination = new ComponentName("org.example.chat", "org.example.chat.Chat");
        TransferSnapshot active =
                asyncCoord.start(
                        "https://example.org/reel/1", VideoQuality.BEST, null, true, destination);
        Settings.setTheme(app, Settings.Theme.DARK);
        try (var downloadDark =
                Robolectric.buildActivity(
                                VideoDownloadActivity.class,
                                new Intent(app, VideoDownloadActivity.class)
                                        .setAction(VideoDownloadActivity.OPEN)
                                        .putExtra(VideoDownloadActivity.TRANSFER, active.id))
                        .setup()) {
            downloadDark
                    .get()
                    .onChanged(active.withProgress(45, "Downloading video… 45% (12.4 / 27.5 MiB)"));
            UiPreviewCapture.captureSheet(downloadDark.get(), "13_drawer_video_download_dark.png");
        } finally {
            gate.countDown();
            asyncCoord.discard(active.id);
            worker.shutdownNow();
        }

        final boolean[] failNext = {false};
        VideoExtractor.Runtime syncRuntime =
                new VideoExtractor.Runtime() {
                    @Override
                    public void init() {}

                    @Override
                    public void download(
                            VideoExtractor.DownloadSpec spec,
                            String processId,
                            VideoExtractor.ProgressListener progress)
                            throws Exception {
                        if (failNext[0]) {
                            throw new IOException("Connection timed out while fetching media.");
                        }
                        Files.write(
                                new File(spec.workDir, "video.mp4").toPath(),
                                new byte[24_000]);
                    }

                    @Override
                    public String inspectFormats(String url, String processId) {
                        return "{}";
                    }

                    @Override
                    public void cancel(String processId) {}
                };
        TransferCoordinator listCoord = coordinator(syncRuntime, Runnable::run);
        TransferCoordinator.setSharedForTests(listCoord);
        TransferSnapshot ready =
                listCoord.start(
                        "https://youtube.com/watch?v=1", VideoQuality.STANDARD, null, false, null);
        failNext[0] = true;
        TransferSnapshot failed =
                listCoord.start(
                        "https://vimeo.com/987654", VideoQuality.MOBILE, null, false, null);

        Settings.setTheme(app, Settings.Theme.LIGHT);
        try (var listLight = Robolectric.buildActivity(VideoTransfersActivity.class).setup()) {
            UiPreviewCapture.captureFullScreen(listLight.get(), "14_downloads_list_light.png");
        } finally {
            listCoord.discard(ready.id);
            listCoord.discard(failed.id);
        }

        Settings.setTheme(app, Settings.Theme.DARK);
        try (var emptyDark = Robolectric.buildActivity(VideoTransfersActivity.class).setup()) {
            UiPreviewCapture.captureViewport(emptyDark.get(), "15_downloads_empty_dark.png");
        }
    }

    private TransferCoordinator coordinator(
            VideoExtractor.Runtime runtime, java.util.concurrent.Executor worker) {
        return new TransferCoordinator(
                app,
                storeDir,
                () ->
                        new VideoExtractor(
                                app,
                                runtime,
                                System::currentTimeMillis,
                                path -> 2L * 1024 * 1024 * 1024,
                                url -> url,
                                10L),
                System::currentTimeMillis,
                System::currentTimeMillis,
                worker,
                Runnable::run,
                new TransferCoordinator.NotificationSink() {
                    @Override
                    public void publish(TransferSnapshot snapshot) {}

                    @Override
                    public void cancel(int notificationId) {}
                });
    }
}
