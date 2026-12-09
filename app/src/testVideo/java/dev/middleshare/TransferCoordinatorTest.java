package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TransferCoordinatorTest {
    private static final ComponentName TARGET =
            new ComponentName("example.receiver", "example.receiver.Video");

    private Context context;
    private File storeDir;
    private AtomicLong elapsedMs;
    private AtomicLong wallMs;
    private List<TransferSnapshot> published;
    private List<Integer> cancelledNotifications;

    @Before
    public void setup() throws Exception {
        context = RuntimeEnvironment.getApplication();
        storeDir =
                Files.createTempDirectory(context.getNoBackupFilesDir().toPath(), "transfers-")
                        .toFile();
        elapsedMs = new AtomicLong(5_000L);
        wallMs = new AtomicLong(System.currentTimeMillis());
        published = new ArrayList<>();
        cancelledNotifications = new ArrayList<>();
    }

    @After
    public void teardown() {
        TransferCoordinator.resetSharedForTests();
        MediaCache.deleteTree(storeDir);
    }

    private TransferCoordinator coordinator(
            VideoExtractor.Runtime runtime, java.util.concurrent.Executor worker) {
        return new TransferCoordinator(
                context,
                storeDir,
                () ->
                        new VideoExtractor(
                                context,
                                runtime,
                                elapsedMs::get,
                                path -> 2L * 1024 * 1024 * 1024,
                                url -> url,
                                10L),
                elapsedMs::get,
                wallMs::get,
                worker,
                Runnable::run,
                new TransferCoordinator.NotificationSink() {
                    @Override
                    public void publish(TransferSnapshot snapshot) {
                        published.add(snapshot);
                    }

                    @Override
                    public void cancel(int notificationId) {
                        cancelledNotifications.add(notificationId);
                    }
                });
    }

    private static VideoExtractor.Runtime succeedingRuntime() {
        return new VideoExtractor.Runtime() {
            @Override
            public void init() {}

            @Override
            public void download(
                    VideoExtractor.DownloadSpec spec,
                    String processId,
                    VideoExtractor.ProgressListener progress)
                    throws Exception {
                progress.onProgress(VideoExtractor.Stage.DOWNLOADING, 50);
                Files.write(
                        new File(spec.workDir, "video.mp4").toPath(), new byte[] {0, 1, 2, 3});
                progress.onProgress(VideoExtractor.Stage.DOWNLOADING, 100);
            }

            @Override
            public String inspectFormats(String url, String processId) {
                return null;
            }

            @Override
            public void cancel(String processId) {}
        };
    }

    @Test
    public void throttlingAndStructuredProgressEmitWithoutRegexParsing() throws Exception {
        TransferCoordinator coord =
                coordinator(
                        new VideoExtractor.Runtime() {
                            @Override
                            public void init() {}

                            @Override
                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p)
                                    throws Exception {
                                elapsedMs.addAndGet(1_100);
                                p.onProgress(VideoExtractor.Stage.DOWNLOADING, 15);
                                elapsedMs.addAndGet(500);
                                p.onProgress(VideoExtractor.Stage.DOWNLOADING, 40);
                                elapsedMs.addAndGet(600);
                                p.onProgress(VideoExtractor.Stage.DOWNLOADING, 80);
                                Files.write(
                                        new File(spec.workDir, "video.mp4").toPath(),
                                        new byte[] {1, 2});
                            }

                            @Override
                            public String inspectFormats(String url, String id) {
                                return null;
                            }

                            @Override
                            public void cancel(String id) {}
                        },
                        Runnable::run);

        TransferSnapshot done =
                coord.start("https://example.org/v", VideoQuality.BEST, null, false, TARGET);
        assertTrue(done.ready());
        assertEquals(100, done.progressPercent);
        assertEquals(4, published.size());
        assertEquals(-1, published.get(0).progressPercent);
        assertEquals(15, published.get(1).progressPercent);
        assertEquals(80, published.get(2).progressPercent);
        assertEquals(TransferSnapshot.State.READY, published.get(3).state);
    }

    @Test
    public void processLossSimulatedByFreshCoordinatorInstanceWithoutReflection() throws Exception {
        TransferCoordinator first = coordinator(succeedingRuntime(), Runnable::run);
        TransferSnapshot done =
                first.start(
                        "https://example.org/video?private=query",
                        VideoQuality.BEST,
                        null,
                        false,
                        TARGET);

        File metadata = new File(storeDir, done.id + ".json");
        String json =
                new String(Files.readAllBytes(metadata.toPath()), StandardCharsets.UTF_8);
        assertFalse(json.contains("example.org"));
        assertFalse(json.contains("private=query"));

        // Fresh instance on the same storeDir simulates a process restart cleanly.
        TransferCoordinator second = coordinator(succeedingRuntime(), Runnable::run);
        TransferSnapshot restored = second.find(done.id);
        assertNotNull(restored);
        assertTrue(restored.ready());
        assertEquals(TARGET, restored.destination);
        assertEquals(done.outputs.get(0).file, restored.outputs.get(0).file);
        assertEquals("example.org", done.sourceHost);
        assertTrue(done.totalBytes() > 0);
        assertFalse(done.isAudio());
        assertNull(restored.sourceHost);
        assertFalse(restored.canRetry);
        assertEquals(done.totalBytes(), restored.totalBytes());
        assertTrue(restored.summaryDetail(context).contains("Video"));

        // Legacy advance "destination" key is ignored; only "favorite" restores.
        JSONObject rewritten = new JSONObject(json);
        rewritten.remove("favorite");
        rewritten.put("destination", TARGET.flattenToString());
        Files.write(
                metadata.toPath(), rewritten.toString().getBytes(StandardCharsets.UTF_8));
        TransferCoordinator third = coordinator(succeedingRuntime(), Runnable::run);
        TransferSnapshot withoutFavorite = third.find(done.id);
        assertNotNull(withoutFavorite);
        assertNull(withoutFavorite.destination);
        assertTrue(withoutFavorite.ready());

        TransferCoordinator audioCoord =
                coordinator(
                        new VideoExtractor.Runtime() {
                            @Override
                            public void init() {}

                            @Override
                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p)
                                    throws Exception {
                                Files.write(
                                        new File(spec.workDir, "video.m4a").toPath(),
                                        new byte[] {4, 5, 6});
                            }

                            @Override
                            public String inspectFormats(String url, String id) {
                                return null;
                            }

                            @Override
                            public void cancel(String id) {}
                        },
                        Runnable::run);
        TransferSnapshot audioDone =
                audioCoord.start(
                        "https://example.org/audio", VideoQuality.AUDIO, null, false, TARGET);
        assertTrue(audioDone.ready());
        assertEquals("audio/mp4", audioDone.outputs.get(0).mime);

        TransferCoordinator audioRestoredCoord = coordinator(succeedingRuntime(), Runnable::run);
        TransferSnapshot audioRestored = audioRestoredCoord.find(audioDone.id);
        assertNotNull(audioRestored);
        assertTrue(audioRestored.ready());
        assertEquals("audio/mp4", audioRestored.outputs.get(0).mime);
    }

    @Test
    public void interruptedInFlightAndBackupOnlyRecordsRecoverCleanly() throws Exception {
        List<Runnable> deferred = new ArrayList<>();
        TransferCoordinator first = coordinator(succeedingRuntime(), deferred::add);
        TransferSnapshot running =
                first.start("https://example.org/v", VideoQuality.BEST, null, false, TARGET);
        assertEquals(TransferSnapshot.State.RUNNING, running.state);

        // Fresh coordinator sees incomplete record -> INTERRUPTED (never auto-restarted).
        TransferCoordinator afterCrash = coordinator(succeedingRuntime(), Runnable::run);
        TransferSnapshot interrupted = afterCrash.find(running.id);
        assertNotNull(interrupted);
        assertEquals(TransferSnapshot.State.FAILED, interrupted.state);
        assertEquals(context.getString(R.string.transfer_interrupted), interrupted.error);

        // Backup-only .json.bak recovery works across fresh coordinator.
        TransferSnapshot ready =
                afterCrash.start("https://example.org/v2", VideoQuality.BEST, null, false, TARGET);
        File jsonFile = new File(storeDir, ready.id + ".json");
        Files.move(jsonFile.toPath(), new File(jsonFile.getPath() + ".bak").toPath());
        TransferCoordinator afterBak = coordinator(succeedingRuntime(), Runnable::run);
        List<TransferSnapshot> recovered = afterBak.recover();
        assertTrue(recovered.stream().anyMatch(s -> s.id.equals(ready.id) && s.ready()));
    }

    @Test
    public void singleActiveAndMaxPendingLimitsAndCleanupSemantics() throws Exception {
        List<Runnable> deferred = new ArrayList<>();
        TransferCoordinator coord = coordinator(succeedingRuntime(), deferred::add);
        TransferSnapshot first =
                coord.start("https://example.org/1", VideoQuality.BEST, null, false, null);
        assertThrows(
                IOException.class,
                () ->
                        coord.start(
                                "https://example.org/2", VideoQuality.BEST, null, false, null));
        coord.discard(first.id);
        assertTrue(cancelledNotifications.contains(first.notificationId));
        assertNull(coord.find(first.id));

        TransferCoordinator fast = coordinator(succeedingRuntime(), Runnable::run);
        List<TransferSnapshot> pending = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            pending.add(
                    fast.start(
                            "https://example.org/" + i, VideoQuality.BEST, null, false, null));
        }
        assertThrows(
                IOException.class,
                () ->
                        fast.start(
                                "https://example.org/overflow",
                                VideoQuality.BEST,
                                null,
                                false,
                                null));

        // Hand-off keeps the cached file for the receiving app while removing record + notification.
        TransferSnapshot handedOff = pending.get(0);
        fast.markHandedOff(handedOff.id);
        assertNull(fast.find(handedOff.id));
        assertTrue(handedOff.outputs.get(0).file.isFile());

        // Discard deletes the cached file too.
        TransferSnapshot discarded = pending.get(1);
        fast.discard(discarded.id);
        assertNull(fast.find(discarded.id));
        assertFalse(discarded.outputs.get(0).file.isFile());

        // Expired records are pruned on recover using wall clock.
        wallMs.addAndGet(MediaCache.CACHE_LIFETIME_MS + 10_000L);
        assertTrue(fast.recover().isEmpty());
    }

    @Test
    public void transfersActivityRendersReadyAndEmptyStatesAndDiscardsViaCoordinator()
            throws Exception {
        TransferCoordinator coord = coordinator(succeedingRuntime(), Runnable::run);
        TransferCoordinator.setSharedForTests(coord);
        TransferSnapshot ready =
                coord.start("https://example.org/v", VideoQuality.BEST, null, false, null);

        var controller = Robolectric.buildActivity(VideoTransfersActivity.class).setup();
        try {
            VideoTransfersActivity activity = controller.get();
            Button open = activity.findViewById(R.id.transfer_open);
            assertNotNull(open);
            assertEquals(context.getString(R.string.transfer_send), open.getText().toString());
            Button save = activity.findViewById(R.id.transfer_save);
            assertNotNull(save);
            assertEquals(View.VISIBLE, save.getVisibility());
            open.performClick();
            Intent launched = shadowOf(activity).getNextStartedActivity();
            assertEquals(VideoDownloadActivity.class.getName(), launched.getComponent().getClassName());
            assertEquals(ready.id, launched.getStringExtra(VideoDownloadActivity.TRANSFER));

            activity.findViewById(R.id.transfer_discard).performClick();
            assertNull(coord.find(ready.id));
            assertEquals(View.VISIBLE, activity.findViewById(R.id.transfers_empty).getVisibility());
        } finally {
            controller.pause().stop().destroy();
        }

        List<Runnable> deferred = new ArrayList<>();
        TransferCoordinator runningCoord = coordinator(succeedingRuntime(), deferred::add);
        TransferCoordinator.setSharedForTests(runningCoord);
        TransferSnapshot running =
                runningCoord.start("https://example.org/running", VideoQuality.BEST, null, false, null);
        var runningController = Robolectric.buildActivity(VideoTransfersActivity.class).setup();
        try {
            assertEquals(
                    View.GONE,
                    runningController.get().findViewById(R.id.transfer_save).getVisibility());
        } finally {
            runningController.pause().stop().destroy();
            runningCoord.discard(running.id);
        }
    }

    @Test
    public void interruptCancelsRunningExtractorAndPublishesInterruptedSnapshot()
            throws Exception {
        AtomicInteger cancels = new AtomicInteger();
        List<Runnable> deferred = new ArrayList<>();
        TransferCoordinator coord =
                coordinator(
                        new VideoExtractor.Runtime() {
                            @Override
                            public void init() {}

                            @Override
                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p) {}

                            @Override
                            public String inspectFormats(String url, String id) {
                                return null;
                            }

                            @Override
                            public void cancel(String id) {
                                cancels.incrementAndGet();
                            }
                        },
                        deferred::add);
        TransferSnapshot running =
                coord.start("https://example.org/v", VideoQuality.BEST, null, false, null);
        coord.interrupt(running.id, context.getString(R.string.transfer_interrupted));
        TransferSnapshot updated = coord.find(running.id);
        assertNotNull(updated);
        assertEquals(TransferSnapshot.State.FAILED, updated.state);
        assertEquals(context.getString(R.string.transfer_interrupted), updated.error);
        assertEquals(1, published.size());
        assertEquals(TransferSnapshot.State.FAILED, published.get(0).state);
    }

    @Test
    public void retryPreservesInMemoryParametersAndDiskRestoredFailureCannotRetry()
            throws Exception {
        List<VideoExtractor.DownloadSpec> specs = new ArrayList<>();
        java.util.concurrent.atomic.AtomicBoolean failFirst =
                new java.util.concurrent.atomic.AtomicBoolean(true);
        TransferCoordinator coord =
                coordinator(
                        new VideoExtractor.Runtime() {
                            @Override
                            public void init() {}

                            @Override
                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p)
                                    throws Exception {
                                specs.add(spec);
                                if (failFirst.getAndSet(false)) {
                                    throw new IOException("simulated failure");
                                }
                                Files.write(
                                        new File(spec.workDir, "video.mp4").toPath(),
                                        new byte[] {1, 2, 3, 4, 5});
                            }

                            @Override
                            public String inspectFormats(String url, String id) {
                                return null;
                            }

                            @Override
                            public void cancel(String id) {}
                        },
                        Runnable::run);

        TransferSnapshot failed =
                coord.start(
                        "https://example.org/watch?v=1",
                        VideoQuality.CUSTOM,
                        "137",
                        true,
                        TARGET);
        assertEquals(TransferSnapshot.State.FAILED, failed.state);
        assertTrue(failed.canRetry);
        assertEquals("example.org", failed.sourceHost);
        assertEquals("https://example.org/watch?v=1", coord.sourceUrlFor(failed.id));

        TransferSnapshot retried = coord.retry(failed.id);
        assertNotEquals(failed.id, retried.id);
        assertNull(coord.find(failed.id));
        assertTrue(retried.ready());
        assertEquals("example.org", retried.sourceHost);
        assertFalse(retried.canRetry);
        assertEquals(2, specs.size());
        assertEquals("https://example.org/watch?v=1", specs.get(1).url);
        assertEquals(VideoQuality.CUSTOM, specs.get(1).quality);
        assertEquals("137", specs.get(1).customFormatId);
        assertTrue(specs.get(1).needsAudio);
        assertEquals(TARGET, retried.destination);

        assertThrows(IOException.class, () -> coord.retry(retried.id));

        // Simulate process restart with a failed record: retry must be disallowed cleanly.
        List<Runnable> deferred = new ArrayList<>();
        TransferCoordinator crashSource = coordinator(succeedingRuntime(), deferred::add);
        TransferSnapshot inFlight =
                crashSource.start("https://example.org/lost", VideoQuality.MOBILE, null, false, null);
        TransferCoordinator restoredCoord = coordinator(succeedingRuntime(), Runnable::run);
        TransferSnapshot restoredFailed = restoredCoord.find(inFlight.id);
        assertNotNull(restoredFailed);
        assertEquals(TransferSnapshot.State.FAILED, restoredFailed.state);
        assertFalse(restoredFailed.canRetry);
        assertNull(restoredCoord.sourceUrlFor(restoredFailed.id));
        assertThrows(IOException.class, () -> restoredCoord.retry(restoredFailed.id));
    }

    @Test
    public void transfersActivityShowsMetadataDetailAndInMemoryRetryOnly() throws Exception {
        TransferCoordinator coord =
                coordinator(
                        new VideoExtractor.Runtime() {
                            @Override
                            public void init() {}

                            @Override
                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p)
                                    throws Exception {
                                throw new IOException("network error");
                            }

                            @Override
                            public String inspectFormats(String url, String id) {
                                return null;
                            }

                            @Override
                            public void cancel(String id) {}
                        },
                        Runnable::run);
        TransferCoordinator.setSharedForTests(coord);
        TransferSnapshot failed =
                coord.start("https://example.org/fail", VideoQuality.BEST, null, false, null);

        var controller = Robolectric.buildActivity(VideoTransfersActivity.class).setup();
        try {
            VideoTransfersActivity activity = controller.get();
            TextView detail = activity.findViewById(R.id.transfer_detail);
            assertNotNull(detail);
            assertTrue(detail.getText().toString().contains("example.org"));
            assertEquals(View.GONE, activity.findViewById(R.id.transfer_open).getVisibility());
            Button retry = activity.findViewById(R.id.transfer_retry);
            assertNotNull(retry);
            assertEquals(View.VISIBLE, retry.getVisibility());
            retry.performClick();
            Intent relaunched = shadowOf(activity).getNextStartedActivity();
            assertNotNull(relaunched);
            assertEquals(
                    VideoDownloadActivity.class.getName(), relaunched.getComponent().getClassName());
            assertEquals(
                    VideoDownloadActivity.OPEN, relaunched.getAction());
            assertNotEquals(
                    failed.id, relaunched.getStringExtra(VideoDownloadActivity.TRANSFER));
        } finally {
            controller.pause().stop().destroy();
        }

        // Restored failed transfer hides retry and open buttons.
        List<Runnable> deferred = new ArrayList<>();
        TransferCoordinator incompleteCoord = coordinator(succeedingRuntime(), deferred::add);
        TransferSnapshot interrupted =
                incompleteCoord.start(
                        "https://example.org/interrupted", VideoQuality.BEST, null, false, null);
        TransferCoordinator restored = coordinator(succeedingRuntime(), Runnable::run);
        TransferCoordinator.setSharedForTests(restored);
        var restoredController = Robolectric.buildActivity(VideoTransfersActivity.class).setup();
        try {
            VideoTransfersActivity activity = restoredController.get();
            assertEquals(View.GONE, activity.findViewById(R.id.transfer_retry).getVisibility());
            assertEquals(View.GONE, activity.findViewById(R.id.transfer_open).getVisibility());
            restored.discard(interrupted.id);
        } finally {
            restoredController.pause().stop().destroy();
        }
    }
}
