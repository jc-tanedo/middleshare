package dev.middleshare;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Tests Material 3 progress indicator and destination badge rendering in VideoDownloadActivity. */
@RunWith(RobolectricTestRunner.class)
public class VideoDownloadUiTest {
    private Context context;
    private File storeDir;

    @Before
    public void setUp() throws Exception {
        context = RuntimeEnvironment.getApplication();
        storeDir =
                Files.createTempDirectory(context.getNoBackupFilesDir().toPath(), "ui-transfers-")
                        .toFile();
    }

    @After
    public void tearDown() {
        TransferCoordinator.resetSharedForTests();
        MediaCache.deleteTree(storeDir);
    }

    @Test
    public void videoDownloadActivityUpdatesLinearProgressAndDestinationPill() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch gate = new CountDownLatch(1);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        VideoExtractor.Runtime runtime =
                new VideoExtractor.Runtime() {
                    @Override
                    public void init() {}

                    @Override
                    public void download(
                            VideoExtractor.DownloadSpec spec,
                            String processId,
                            VideoExtractor.ProgressListener progress)
                            throws Exception {
                        progress.onProgress(VideoExtractor.Stage.STARTING, 0);
                        started.countDown();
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
        TransferCoordinator coordinator =
                new TransferCoordinator(
                        context,
                        storeDir,
                        () ->
                                new VideoExtractor(
                                        context,
                                        runtime,
                                        () -> 1_000L,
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
        TransferCoordinator.setSharedForTests(coordinator);

        ComponentName destination =
                new ComponentName("org.example.chat", "org.example.chat.ShareActivity");
        TransferSnapshot pending =
                coordinator.start(
                        "https://example.com/reel/1",
                        VideoQuality.BEST,
                        null,
                        true,
                        destination);
        assertTrue(started.await(5, TimeUnit.SECONDS));

        var controller =
                Robolectric.buildActivity(
                                VideoDownloadActivity.class,
                                new Intent(context, VideoDownloadActivity.class)
                                        .setAction(VideoDownloadActivity.OPEN)
                                        .putExtra(VideoDownloadActivity.TRANSFER, pending.id))
                        .setup();
        try {
            VideoDownloadActivity activity = controller.get();
            LinearProgressIndicator indicator = activity.findViewById(R.id.share_progress_bar);
            assertNotNull(indicator);
            assertTrue(indicator.isIndeterminate());

            TextView pill = activity.findViewById(R.id.share_destination_pill);
            assertNotNull(pill);
            assertEquals(View.VISIBLE, pill.getVisibility());
            assertTrue(pill.getText().toString().contains("ShareActivity"));

            activity.onChanged(pending.withProgress(45, "Downloading… 45%"));
            assertFalse(indicator.isIndeterminate());
            assertEquals(45, indicator.getProgress());
        } finally {
            gate.countDown();
            controller.pause().stop().destroy();
            coordinator.discard(pending.id);
            worker.shutdownNow();
            worker.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    public void failedTransferOffersRetryAndCleanLinkActions() throws Exception {
        java.util.concurrent.atomic.AtomicBoolean shouldFail =
                new java.util.concurrent.atomic.AtomicBoolean(true);
        VideoExtractor.Runtime runtime =
                new VideoExtractor.Runtime() {
                    @Override
                    public void init() {}

                    @Override
                    public void download(
                            VideoExtractor.DownloadSpec spec,
                            String processId,
                            VideoExtractor.ProgressListener progress)
                            throws Exception {
                        if (shouldFail.get()) {
                            throw new java.io.IOException("transient network failure");
                        }
                    }

                    @Override
                    public String inspectFormats(String url, String processId) {
                        return "{}";
                    }

                    @Override
                    public void cancel(String processId) {}
                };
        TransferCoordinator coordinator =
                new TransferCoordinator(
                        context,
                        storeDir,
                        () ->
                                new VideoExtractor(
                                        context,
                                        runtime,
                                        () -> 1_000L,
                                        path -> 2L * 1024 * 1024 * 1024,
                                        url -> url,
                                        10L),
                        System::currentTimeMillis,
                        System::currentTimeMillis,
                        Runnable::run,
                        Runnable::run,
                        new TransferCoordinator.NotificationSink() {
                            @Override
                            public void publish(TransferSnapshot snapshot) {}

                            @Override
                            public void cancel(int notificationId) {}
                        });
        TransferCoordinator.setSharedForTests(coordinator);

        String dirtyUrl = "https://youtu.be/abc?si=track&t=42";
        TransferSnapshot failedForClean =
                coordinator.start(dirtyUrl, VideoQuality.MOBILE, null, false, null);
        var cleanController =
                Robolectric.buildActivity(
                                VideoDownloadActivity.class,
                                new Intent(context, VideoDownloadActivity.class)
                                        .setAction(VideoDownloadActivity.OPEN)
                                        .putExtra(VideoDownloadActivity.TRANSFER, failedForClean.id))
                        .setup();
        try {
            VideoDownloadActivity activity = cleanController.get();
            View retryBtn = activity.findViewById(R.id.video_retry);
            View cleanBtn = activity.findViewById(R.id.share_clean_link);
            assertNotNull(retryBtn);
            assertNotNull(cleanBtn);
            cleanBtn.performClick();
            Intent chooser = shadowOf(activity).getNextStartedActivity();
            assertNotNull(chooser);
            assertEquals(Intent.ACTION_CHOOSER, chooser.getAction());
            Intent inner = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
            assertNotNull(inner);
            assertEquals("https://youtu.be/abc?t=42", inner.getStringExtra(Intent.EXTRA_TEXT));
        } finally {
            cleanController.pause().stop().destroy();
            coordinator.discard(failedForClean.id);
        }

        // Now test one-tap retry on a failed transfer.
        TransferSnapshot failedForRetry =
                coordinator.start(dirtyUrl, VideoQuality.MOBILE, null, false, null);
        var retryController =
                Robolectric.buildActivity(
                                VideoDownloadActivity.class,
                                new Intent(context, VideoDownloadActivity.class)
                                        .setAction(VideoDownloadActivity.OPEN)
                                        .putExtra(VideoDownloadActivity.TRANSFER, failedForRetry.id))
                        .setup();
        try {
            VideoDownloadActivity activity = retryController.get();
            shouldFail.set(false);
            activity.findViewById(R.id.video_retry).performClick();
            Intent relaunched = shadowOf(activity).getNextStartedActivity();
            assertNotNull(relaunched);
            assertEquals(
                    VideoDownloadActivity.class.getName(), relaunched.getComponent().getClassName());
            assertEquals(VideoDownloadActivity.OPEN, relaunched.getAction());
            String nextId = relaunched.getStringExtra(VideoDownloadActivity.TRANSFER);
            assertNotNull(nextId);
            assertNotEquals(failedForRetry.id, nextId);
            assertTrue(activity.isFinishing());
            coordinator.discard(nextId);
        } finally {
            retryController.pause().stop().destroy();
        }
    }
}
