package dev.middleshare;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/** Owns the Android foreground lifecycle for an active Transfer. */
public final class VideoDownloadService extends Service
        implements TransferCoordinator.Observer {
    static final String START = "dev.middleshare.DOWNLOAD_START";
    static final String CANCEL = "dev.middleshare.DOWNLOAD_CANCEL";
    static final String CHANNEL = "video-downloads";

    private String activeId;
    private PowerManager.WakeLock wakeLock;
    private boolean foreground;
    private int lastStartId;

    @Override
    public void onCreate() {
        super.onCreate();
        VideoNotifications.createChannel(this);
        TransferCoordinator coordinator = TransferCoordinator.shared(this);
        for (TransferSnapshot recovered : coordinator.recover()) {
            if (recovered.completed()) VideoNotifications.publish(this, recovered);
        }
        coordinator.observe(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        lastStartId = startId;
        if (intent == null) {
            stopSelf(lastStartId);
            return START_NOT_STICKY;
        }
        String transferId = intent.getStringExtra(VideoDownloadActivity.TRANSFER);
        TransferCoordinator coordinator = TransferCoordinator.shared(this);
        if (CANCEL.equals(intent.getAction())) {
            coordinator.discard(transferId);
            TransferSnapshot next = coordinator.activeTransfer();
            if (next != null && !next.completed()) {
                promoteForeground(next);
            } else {
                stopForegroundWork();
            }
            return START_NOT_STICKY;
        }
        TransferSnapshot active = coordinator.activeTransfer();
        TransferSnapshot snapshot =
                active != null && !active.completed() ? active : coordinator.find(transferId);
        if (snapshot == null || snapshot.removed()) {
            stopSelf(lastStartId);
            return START_NOT_STICKY;
        }
        if (!snapshot.completed()) {
            promoteForeground(snapshot);
        } else {
            activeId = snapshot.id;
            onChanged(snapshot);
        }
        return START_NOT_STICKY;
    }

    private void promoteForeground(TransferSnapshot snapshot) {
        activeId = snapshot.id;
        Notification notification = VideoNotifications.notification(this, snapshot);
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                    snapshot.notificationId,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(snapshot.notificationId, notification);
        }
        foreground = true;
        if (wakeLock == null) {
            wakeLock =
                    getSystemService(PowerManager.class)
                            .newWakeLock(
                                    PowerManager.PARTIAL_WAKE_LOCK, "MiddleShare:video-download");
        }
        if (!wakeLock.isHeld()) {
            wakeLock.acquire(VideoExtractor.MAX_DURATION_MS + 60_000);
        }
    }

    private void stopForegroundWork() {
        if (foreground) stopForeground(STOP_FOREGROUND_REMOVE);
        foreground = false;
        releaseWakeLock();
        activeId = null;
        stopSelf(lastStartId);
    }

    @Override
    public void onChanged(TransferSnapshot snapshot) {
        if (!snapshot.id.equals(activeId)) return;
        if (snapshot.removed() || snapshot.completed()) {
            TransferSnapshot next = TransferCoordinator.shared(this).activeTransfer();
            if (next != null && !next.completed() && !next.id.equals(activeId)) {
                promoteForeground(next);
                return;
            }
            stopForegroundWork();
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
    }

    @Override
    public void onTimeout(int startId, int foregroundServiceType) {
        TransferCoordinator.shared(this).interruptActive(getString(R.string.transfer_interrupted));
        stopSelf(lastStartId);
    }

    @Override
    public void onDestroy() {
        TransferCoordinator coordinator = TransferCoordinator.shared(this);
        coordinator.forget(this);
        if (activeId != null) {
            coordinator.interruptActive(getString(R.string.transfer_interrupted));
        }
        releaseWakeLock();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
