package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Looper;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class BackgroundVideoTest {
    private static final ComponentName TARGET =
            new ComponentName("example.receiver", "example.receiver.Video");

    private Context context;
    private File storeDir;
    private CountDownLatch gate;
    private ExecutorService worker;
    private AtomicLong elapsedMs;

    @Before
    public void setup() throws Exception {
        context = RuntimeEnvironment.getApplication();
        shadowOf(RuntimeEnvironment.getApplication())
                .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        storeDir =
                Files.createTempDirectory(context.getNoBackupFilesDir().toPath(), "bg-transfers-")
                        .toFile();
        gate = new CountDownLatch(1);
        worker = Executors.newSingleThreadExecutor();
        elapsedMs = new AtomicLong(10_000L);
        var pm = shadowOf(context.getPackageManager());
        ActivityInfo info = pm.addActivityIfNotPresent(TARGET);
        info.enabled = true;
        info.exported = true;
        info.applicationInfo.enabled = true;
        info.nonLocalizedLabel = "Receiver";
        android.content.IntentFilter filter = new android.content.IntentFilter(Intent.ACTION_SEND);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        try {
            filter.addDataType("video/mp4");
        } catch (Exception impossible) {
            throw new AssertionError(impossible);
        }
        pm.addIntentFilterForActivity(TARGET, filter);
    }

    @After
    public void teardown() {
        TransferCoordinator.resetSharedForTests();
        worker.shutdownNow();
        MediaCache.deleteTree(storeDir);
    }

    private TransferCoordinator coordinator(boolean immediate) {
        VideoExtractor.Runtime runtime =
                new VideoExtractor.Runtime() {
                    @Override
                    public void init() {}

                    @Override
                    public void download(
                            VideoExtractor.DownloadSpec spec,
                            String id,
                            VideoExtractor.ProgressListener progress)
                            throws Exception {
                        progress.onProgress(VideoExtractor.Stage.DOWNLOADING, 50);
                        gate.await();
                        Files.write(
                                new File(spec.workDir, "video.mp4").toPath(),
                                new byte[] {0, 1, 2, 3});
                    }

                    @Override
                    public String inspectFormats(String url, String id) {
                        return null;
                    }

                    @Override
                    public void cancel(String id) {
                        gate.countDown();
                    }
                };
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
                System::currentTimeMillis,
                immediate ? Runnable::run : worker,
                command -> {
                    if (immediate) command.run();
                    else new android.os.Handler(Looper.getMainLooper()).post(command);
                },
                TransferCoordinator.androidNotificationSink(context));
    }

    private TransferSnapshot startAsync(TransferCoordinator coord, ComponentName destination)
            throws Exception {
        return coord.start(
                "https://example.org/video?private=query",
                VideoQuality.BEST,
                null,
                false,
                destination);
    }

    private void awaitCompletion(TransferCoordinator coord, String id) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        TransferCoordinator.Observer observer =
                snapshot -> {
                    if (snapshot.id.equals(id) && snapshot.completed()) done.countDown();
                };
        coord.observe(observer);
        try {
            TransferSnapshot current = coord.find(id);
            if (current != null && current.completed()) return;
            gate.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (done.getCount() > 0 && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle();
                done.await(15, TimeUnit.MILLISECONDS);
            }
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(0, done.getCount());
        } finally {
            coord.forget(observer);
        }
    }

    @Test
    public void closingDrawerKeepsServiceDownloadAndReadyNotificationUntilHandoff()
            throws Exception {
        TransferCoordinator coord = coordinator(false);
        TransferCoordinator.setSharedForTests(coord);
        TransferSnapshot snapshot = startAsync(coord, TARGET);

        var serviceController = Robolectric.buildService(VideoDownloadService.class).create();
        var service = serviceController.get();
        service.onStartCommand(
                new Intent(context, VideoDownloadService.class)
                        .setAction(VideoDownloadService.START)
                        .putExtra(VideoDownloadActivity.TRANSFER, snapshot.id),
                0,
                1);
        var activity =
                Robolectric.buildActivity(
                                VideoDownloadActivity.class,
                                new Intent(context, VideoDownloadActivity.class)
                                        .setAction(VideoDownloadActivity.OPEN)
                                        .putExtra(VideoDownloadActivity.TRANSFER, snapshot.id))
                        .setup();
        try {
            activity.pause().stop().destroy();
            awaitCompletion(coord, snapshot.id);
            Notification ready =
                    shadowOf(context.getSystemService(NotificationManager.class))
                            .getNotification(snapshot.notificationId);
            assertNotNull(ready);
            assertEquals(
                    context.getString(R.string.transfer_ready),
                    ready.extras.getString(Notification.EXTRA_TITLE));
            assertEquals(0, ready.flags & Notification.FLAG_FOREGROUND_SERVICE);
            assertTrue((ready.flags & Notification.FLAG_ONGOING_EVENT) != 0);
            assertTrue(ready.contentIntent.isImmutable());
            Intent open = shadowOf(ready.contentIntent).getSavedIntent();
            assertEquals(VideoDownloadActivity.class.getName(), open.getComponent().getClassName());
            assertEquals(VideoDownloadActivity.SEND_READY, open.getAction());
            assertNull(open.getParcelableExtra(Intent.EXTRA_STREAM));
            assertTrue(ready.actions.length >= 3);
            Intent saveAction = shadowOf(ready.actions[1].actionIntent).getSavedIntent();
            assertEquals(
                    VideoDownloadActivity.class.getName(),
                    saveAction.getComponent().getClassName());
            assertEquals(VideoDownloadActivity.SAVE_READY, saveAction.getAction());
            assertEquals(snapshot.id, saveAction.getStringExtra(VideoDownloadActivity.TRANSFER));
            var send = Robolectric.buildActivity(VideoDownloadActivity.class, open).setup();
            try {
                Intent outgoing = shadowOf(send.get()).getNextStartedActivity();
                assertNotNull(outgoing);
                assertEquals(TARGET, outgoing.getComponent());
                assertEquals("video/mp4", outgoing.getType());
                assertNotNull(outgoing.getClipData());
                assertTrue((outgoing.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
                assertNull(
                        shadowOf(context.getSystemService(NotificationManager.class))
                                .getNotification(snapshot.notificationId));
                assertNull(coord.find(snapshot.id));
                assertTrue(coord.recover().isEmpty());
            } finally {
                send.pause().stop().destroy();
            }
        } finally {
            coord.discard(snapshot.id);
            serviceController.destroy();
        }
    }

    @Test
    public void cancelActionDeletesStateAndNotificationUsesStructuredProgress() throws Exception {
        List<Runnable> deferred = new ArrayList<>();
        TransferCoordinator coord =
                new TransferCoordinator(
                        context,
                        storeDir,
                        () ->
                                new VideoExtractor(
                                        context,
                                        new VideoExtractor.Runtime() {
                                            public void init() {}

                                            public void download(
                                                    VideoExtractor.DownloadSpec spec,
                                                    String id,
                                                    VideoExtractor.ProgressListener p) {}

                                            public String inspectFormats(String u, String id) {
                                                return null;
                                            }

                                            public void cancel(String id) {}
                                        },
                                        elapsedMs::get,
                                        path -> 2L * 1024 * 1024 * 1024,
                                        url -> url,
                                        10L),
                        elapsedMs::get,
                        System::currentTimeMillis,
                        deferred::add,
                        Runnable::run,
                        TransferCoordinator.androidNotificationSink(context));
        TransferCoordinator.setSharedForTests(coord);
        TransferSnapshot snapshot = startAsync(coord, null);

        var controller = Robolectric.buildService(VideoDownloadService.class).create();
        var service = controller.get();
        try {
            service.onStartCommand(
                    new Intent(context, VideoDownloadService.class)
                            .setAction(VideoDownloadService.START)
                            .putExtra(VideoDownloadActivity.TRANSFER, snapshot.id),
                    0,
                    1);
            Notification indeterminate = VideoNotifications.notification(context, snapshot);
            assertEquals(VideoDownloadService.CHANNEL, indeterminate.getChannelId());
            assertTrue(
                    indeterminate.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE));
            assertEquals(1, indeterminate.actions.length);

            TransferSnapshot determinateSnapshot =
                    snapshot.withProgress(50, "Preparing…");
            Notification determinate =
                    VideoNotifications.notification(context, determinateSnapshot);
            assertEquals(50, determinate.extras.getInt(Notification.EXTRA_PROGRESS));

            Intent cancel = shadowOf(indeterminate.actions[0].actionIntent).getSavedIntent();
            assertEquals(VideoDownloadService.CANCEL, cancel.getAction());
            service.onStartCommand(cancel, 0, 2);
            assertNull(coord.find(snapshot.id));
        } finally {
            coord.discard(snapshot.id);
            controller.destroy();
        }
    }

    @Test
    public void serviceTimeoutProducesAnInterruptedResultAndKeepsItsNotification()
            throws Exception {
        TransferCoordinator coord = coordinator(false);
        TransferCoordinator.setSharedForTests(coord);
        TransferSnapshot snapshot = startAsync(coord, null);
        var controller = Robolectric.buildService(VideoDownloadService.class).create();
        try {
            var service = controller.get();
            service.onStartCommand(
                    new Intent(context, VideoDownloadService.class)
                            .setAction(VideoDownloadService.START)
                            .putExtra(VideoDownloadActivity.TRANSFER, snapshot.id),
                    0,
                    1);
            service.onTimeout(1, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            TransferSnapshot interrupted = coord.find(snapshot.id);
            assertNotNull(interrupted);
            assertTrue(interrupted.completed());
            assertEquals(context.getString(R.string.transfer_interrupted), interrupted.error);
            assertNotNull(
                    shadowOf(context.getSystemService(NotificationManager.class))
                            .getNotification(snapshot.notificationId));
        } finally {
            coord.discard(snapshot.id);
            controller.destroy();
        }
    }

    @Test
    public void drawerStaysOpenUntilCompletionAndUsesNativeShareSheet() throws Exception {
        TransferCoordinator coord = coordinator(false);
        TransferCoordinator.setSharedForTests(coord);
        TransferSnapshot snapshot = startAsync(coord, null);
        var controller =
                Robolectric.buildActivity(
                                VideoDownloadActivity.class,
                                new Intent(context, VideoDownloadActivity.class)
                                        .setAction(Intent.ACTION_SEND)
                                        .putExtra(VideoDownloadActivity.TRANSFER, snapshot.id))
                        .setup();
        try {
            assertFalse(controller.get().isFinishing());
            assertNotNull(controller.get().findViewById(R.id.video_background));
            assertNull(shadowOf(controller.get()).getNextStartedActivity());
            controller.recreate();
            assertFalse(controller.get().isFinishing());
            awaitCompletion(coord, snapshot.id);
            assertNativeShare(shadowOf(controller.get()).getNextStartedActivity());
            controller.pause().resume();
            assertNull(shadowOf(controller.get()).getNextStartedActivity());
            assertNotNull(coord.find(snapshot.id));
        } finally {
            controller.pause().stop().destroy();
            coord.discard(snapshot.id);
        }
    }

    @Test
    @Config(sdk = {28, 35})
    public void minimizedDownloadWaitsForFinishedTapAndNativeShareCanBeRetried() throws Exception {
        TransferCoordinator coord = coordinator(false);
        TransferCoordinator.setSharedForTests(coord);
        TransferSnapshot snapshot = startAsync(coord, null);

        var serviceController = Robolectric.buildService(VideoDownloadService.class).create();
        serviceController
                .get()
                .onStartCommand(
                        new Intent(context, VideoDownloadService.class)
                                .setAction(VideoDownloadService.START)
                                .putExtra(VideoDownloadActivity.TRANSFER, snapshot.id),
                        0,
                        1);
        var drawer =
                Robolectric.buildActivity(
                                VideoDownloadActivity.class,
                                new Intent(context, VideoDownloadActivity.class)
                                        .setAction(Intent.ACTION_SEND)
                                        .putExtra(VideoDownloadActivity.TRANSFER, snapshot.id))
                        .setup();
        try {
            assertFalse(drawer.get().isFinishing());
            drawer.get().findViewById(R.id.video_background).performClick();
            assertTrue(drawer.get().isFinishing());
            drawer.pause().stop().destroy();
            awaitCompletion(coord, snapshot.id);
            assertNull(shadowOf(drawer.get()).getNextStartedActivity());
            Notification ready =
                    shadowOf(context.getSystemService(NotificationManager.class))
                            .getNotification(snapshot.notificationId);
            assertNotNull(ready);
            Intent tap = shadowOf(ready.contentIntent).getSavedIntent();

            // Fresh coordinator instance simulates process reclamation without reflection.
            TransferCoordinator restoredCoord = coordinator(true);
            TransferCoordinator.setSharedForTests(restoredCoord);
            for (int attempt = 0; attempt < 2; attempt++) {
                var share = Robolectric.buildActivity(VideoDownloadActivity.class, tap).setup();
                try {
                    assertNativeShare(shadowOf(share.get()).getNextStartedActivity());
                    share.pause();
                    share.get().onActivityResult(20, android.app.Activity.RESULT_CANCELED, null);
                    assertTrue(share.get().isFinishing());
                    assertNotNull(restoredCoord.find(snapshot.id));
                    assertNotNull(
                            shadowOf(context.getSystemService(NotificationManager.class))
                                    .getNotification(snapshot.notificationId));
                } finally {
                    share.stop().destroy();
                }
            }
            var sent = Robolectric.buildActivity(VideoDownloadActivity.class, tap).setup();
            try {
                Intent chooser = shadowOf(sent.get()).getNextStartedActivity();
                android.content.IntentSender chosen =
                        chooser.getParcelableExtra(Intent.EXTRA_CHOSEN_COMPONENT_INTENT_SENDER);
                if (chosen == null)
                    chosen = chooser.getParcelableExtra(Intent.EXTRA_CHOOSER_RESULT_INTENT_SENDER);
                assertNotNull(chosen);
                var callback =
                        android.app.PendingIntent.getBroadcast(
                                context,
                                0,
                                new Intent(context, VideoShareReceiver.class)
                                        .setData(
                                                android.net.Uri.parse(
                                                        "middleshare://transfer/"
                                                                + snapshot.id
                                                                + "/chosen")),
                                android.app.PendingIntent.FLAG_NO_CREATE
                                        | android.app.PendingIntent.FLAG_ONE_SHOT
                                        | android.app.PendingIntent.FLAG_IMMUTABLE);
                assertNotNull(callback);
                assertEquals(callback.getIntentSender(), chosen);
                callback.send();
                shadowOf(Looper.getMainLooper()).idle();
                assertNull(restoredCoord.find(snapshot.id));
                assertNull(
                        shadowOf(context.getSystemService(NotificationManager.class))
                                .getNotification(snapshot.notificationId));
                assertFalse(
                        context.getPackageManager()
                                .getReceiverInfo(
                                        new ComponentName(context, VideoShareReceiver.class), 0)
                                .exported);
            } finally {
                sent.pause().stop().destroy();
            }
        } finally {
            coord.discard(snapshot.id);
            serviceController.destroy();
        }
    }

    @Test
    public void deniedNotificationsAndPermissionGrantAfterCompletionWorkViaCoordinator()
            throws Exception {
        gate.countDown();
        TransferCoordinator immediate = coordinator(true);
        TransferCoordinator.setSharedForTests(immediate);
        TransferSnapshot ready = startAsync(immediate, TARGET);
        shadowOf(RuntimeEnvironment.getApplication())
                .denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        var controller =
                Robolectric.buildActivity(
                                VideoDownloadActivity.class,
                                new Intent(context, VideoDownloadActivity.class)
                                        .setAction(Intent.ACTION_SEND)
                                        .putExtra(VideoDownloadActivity.TRANSFER, ready.id))
                        .setup();
        try {
            assertEquals(
                    TARGET, shadowOf(controller.get()).getNextStartedActivity().getComponent());
            assertNull(immediate.find(ready.id));
        } finally {
            controller.pause().stop().destroy();
        }

        // Permission grant after completion reposts ready notification.
        gate = new CountDownLatch(1);
        Settings.clearNotificationPrompted(context);
        TransferCoordinator async = coordinator(false);
        TransferCoordinator.setSharedForTests(async);
        TransferSnapshot pending = startAsync(async, TARGET);
        var serviceController = Robolectric.buildService(VideoDownloadService.class).create();
        serviceController
                .get()
                .onStartCommand(
                        new Intent(context, VideoDownloadService.class)
                                .setAction(VideoDownloadService.START)
                                .putExtra(VideoDownloadActivity.TRANSFER, pending.id),
                        0,
                        1);
        var drawer =
                Robolectric.buildActivity(
                                VideoDownloadActivity.class,
                                new Intent(context, VideoDownloadActivity.class)
                                        .setAction(Intent.ACTION_SEND)
                                        .putExtra(VideoDownloadActivity.TRANSFER, pending.id))
                        .setup();
        try {
            drawer.pause();
            awaitCompletion(async, pending.id);
            assertNull(
                    shadowOf(context.getSystemService(NotificationManager.class))
                            .getNotification(pending.notificationId));
            shadowOf(RuntimeEnvironment.getApplication())
                    .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
            drawer.get()
                    .onRequestPermissionsResult(
                            43,
                            new String[] {android.Manifest.permission.POST_NOTIFICATIONS},
                            new int[] {android.content.pm.PackageManager.PERMISSION_GRANTED});
            assertNotNull(
                    shadowOf(context.getSystemService(NotificationManager.class))
                            .getNotification(pending.notificationId));
        } finally {
            drawer.stop().destroy();
            async.discard(pending.id);
            serviceController.destroy();
        }
    }

    private static void assertNativeShare(Intent chooser) {
        assertNotNull(chooser);
        assertEquals(Intent.ACTION_CHOOSER, chooser.getAction());
        assertNull(chooser.getComponent());
        Intent payload = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        assertEquals(Intent.ACTION_SEND, payload.getAction());
        assertEquals("video/mp4", payload.getType());
        assertNull(payload.getComponent());
        assertNull(payload.getPackage());
        assertNotNull(payload.getParcelableExtra(Intent.EXTRA_STREAM));
        assertNotNull(payload.getClipData());
        assertTrue((payload.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
    }

    @Test
    public void servicePromotesQueuedTransferInForegroundAndStopsOnlyWhenQueueEmpties()
            throws Exception {
        CountDownLatch gate1 = new CountDownLatch(1);
        CountDownLatch gate2 = new CountDownLatch(1);
        VideoExtractor.Runtime queuedRuntime =
                new VideoExtractor.Runtime() {
                    @Override
                    public void init() {}

                    @Override
                    public void download(
                            VideoExtractor.DownloadSpec spec,
                            String id,
                            VideoExtractor.ProgressListener p)
                            throws Exception {
                        if (spec.url.endsWith("/1")) gate1.await();
                        else gate2.await();
                        Files.write(
                                new File(spec.workDir, "video.mp4").toPath(),
                                new byte[] {1, 2, 3});
                    }

                    @Override
                    public String inspectFormats(String url, String id) {
                        return null;
                    }

                    @Override
                    public void cancel(String id) {
                        gate1.countDown();
                        gate2.countDown();
                    }
                };
        TransferCoordinator coord =
                new TransferCoordinator(
                        context,
                        storeDir,
                        () ->
                                new VideoExtractor(
                                        context,
                                        queuedRuntime,
                                        elapsedMs::get,
                                        path -> 2L * 1024 * 1024 * 1024,
                                        url -> url,
                                        10L),
                        elapsedMs::get,
                        System::currentTimeMillis,
                        worker,
                        command -> new android.os.Handler(Looper.getMainLooper()).post(command),
                        TransferCoordinator.androidNotificationSink(context));
        TransferCoordinator.setSharedForTests(coord);

        TransferSnapshot first =
                coord.start("https://example.org/1", VideoQuality.BEST, null, false, TARGET);
        TransferSnapshot second =
                coord.start("https://example.org/2", VideoQuality.BEST, null, false, TARGET);
        assertEquals(TransferSnapshot.State.RUNNING, first.state);
        assertEquals(TransferSnapshot.State.QUEUED, second.state);

        Notification queuedNotif = VideoNotifications.notification(context, second);
        assertEquals(
                context.getString(R.string.transfer_queued_title),
                queuedNotif.extras.getString(Notification.EXTRA_TITLE));
        assertTrue(queuedNotif.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE));
        assertEquals(1, queuedNotif.actions.length);

        var serviceController = Robolectric.buildService(VideoDownloadService.class).create();
        var service = serviceController.get();
        try {
            service.onStartCommand(
                    new Intent(context, VideoDownloadService.class)
                            .setAction(VideoDownloadService.START)
                            .putExtra(VideoDownloadActivity.TRANSFER, first.id),
                    0,
                    1);
            service.onStartCommand(
                    new Intent(context, VideoDownloadService.class)
                            .setAction(VideoDownloadService.START)
                            .putExtra(VideoDownloadActivity.TRANSFER, second.id),
                    0,
                    2);

            gate1.countDown();
            awaitCompletion(coord, first.id);
            assertFalse(shadowOf(service).isStoppedBySelf());

            gate2.countDown();
            awaitCompletion(coord, second.id);
            assertTrue(shadowOf(service).isStoppedBySelf());
        } finally {
            coord.discard(first.id);
            coord.discard(second.id);
            serviceController.destroy();
        }
    }

    @Test
    public void editReadyDownloadKeepsOriginalAvailable() throws Exception {
        gate.countDown();
        TransferCoordinator coord = coordinator(true);
        TransferCoordinator.setSharedForTests(coord);
        TransferSnapshot transfer = startAsync(coord, null);
        try (var screen = Robolectric.buildActivity(VideoTransfersActivity.class).setup()) {
            screen.get().findViewById(R.id.transfer_edit).performClick();
            Intent editor = shadowOf(screen.get()).getNextStartedActivity();
            assertEquals(VideoEditorActivity.class.getName(), editor.getComponent().getClassName());
            assertEquals(coord.find(transfer.id).outputs.get(0).uri, editor.getData());
            assertTrue(coord.find(transfer.id).ready());
        }
    }
}
