package dev.middleshare;

import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;

import java.io.IOException;
import java.util.List;

/** Private UI for a Transfer or a notification's direct, user-initiated handoff. */
public class VideoDownloadActivity extends ShareActivity
        implements TransferCoordinator.Observer {
    private static final int REQUEST_NOTIFICATIONS = 43;

    static final String TRANSFER = "dev.middleshare.TRANSFER";
    static final String OPEN = "dev.middleshare.TRANSFER_OPEN";
    static final String SEND_READY = "dev.middleshare.TRANSFER_SEND";

    private String transferId;

    @Override
    public void onCreate(Bundle state) {
        if (state != null && state.getString(TRANSFER) != null) {
            getIntent().putExtra(TRANSFER, state.getString(TRANSFER));
        }
        transferId = getIntent().getStringExtra(TRANSFER);
        super.onCreate(state);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        if (transferId != null) state.putString(TRANSFER, transferId);
        super.onSaveInstanceState(state);
    }

    @Override
    protected boolean handlesVideoTransferDirectly() {
        return true;
    }

    @Override
    protected boolean isVideoDownloadConfirmed() {
        return true;
    }

    @Override
    protected ComponentName initialDestination() {
        TransferSnapshot saved =
                transferId == null ? null : TransferCoordinator.shared(this).find(transferId);
        if (saved != null) return saved.destination;
        String raw = getIntent().getStringExtra(VideoAddon.DESTINATION);
        return raw == null ? null : ComponentName.unflattenFromString(raw);
    }

    @Override
    protected void initVideoTransfer(
            String link, VideoQuality quality, String format, boolean audio)
            throws IOException {
        TransferCoordinator coordinator = TransferCoordinator.shared(this);
        if (getIntent().hasExtra(TRANSFER)) {
            TransferSnapshot saved = coordinator.find(transferId);
            if (saved == null) {
                throw new IOException(getString(R.string.transfer_missing));
            }
            onChanged(saved);
            return;
        }
        TransferSnapshot started =
                coordinator.start(link, quality, format, audio, selectedDestination());
        transferId = started.id;
        getIntent().putExtra(TRANSFER, transferId);
        Intent service =
                new Intent(this, VideoDownloadService.class)
                        .setAction(VideoDownloadService.START)
                        .putExtra(TRANSFER, transferId);
        try {
            startForegroundService(service);
        } catch (RuntimeException error) {
            coordinator.discard(transferId);
            throw error;
        }
        onChanged(started);
    }

    @Override
    protected void onResumeVideoTransfer() {
        TransferCoordinator coordinator = TransferCoordinator.shared(this);
        coordinator.observe(this);
        TransferSnapshot current = transferId == null ? null : coordinator.find(transferId);
        if (current != null) onChanged(current);
        if (isFinishing() || current == null || isSharingActive()) return;
        if (!current.completed() && VideoNotifications.shouldRequest(this)) {
            VideoNotifications.markPrompted(this);
            requestPermissions(
                    new String[] {android.Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICATIONS);
        }
    }

    @Override
    protected void onPauseVideoTransfer() {
        TransferCoordinator.shared(this).forget(this);
    }

    @Override
    public void onChanged(TransferSnapshot snapshot) {
        if (!snapshot.id.equals(transferId) || snapshot.removed()) return;
        setProgressText(getString(R.string.preparing_video));
        setStatusText(snapshot.statusText);
        if (!snapshot.completed() || !isResumedForDispatch()) return;
        if (snapshot.error != null) {
            showError(snapshot.error);
            return;
        }
        if (snapshot.outputs.isEmpty()) {
            showError("There are no files to share.");
            return;
        }
        dispatchOutputs(snapshot.outputs, true);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == REQUEST_NOTIFICATIONS
                && VideoNotifications.allowed(this)
                && transferId != null) {
            TransferCoordinator.shared(this).repostReadyNotification(transferId);
        }
    }

    @Override
    protected Intent shareChooser(List<SharedFile> outputs) {
        return ShareIntents.chooser(
                this, outputs, VideoShareReceiver.callback(this, transferId));
    }

    @Override
    protected void shareDispatched(boolean handedOffDirectly) {
        if (handedOffDirectly && transferId != null) {
            TransferCoordinator.shared(this).markHandedOff(transferId);
        }
    }

    @Override
    protected void cancelShare() {
        if (transferId != null) TransferCoordinator.shared(this).discard(transferId);
        finish();
    }
}
