package dev.middleshare;

import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;

import java.io.IOException;

/** Private Share Entry shell for confirmed or resumed video Transfers. */
public class VideoDownloadActivity extends SheetActivity
        implements TransferCoordinator.Observer {
    private static final int REQUEST_SHARE = 20;
    private static final int REQUEST_NOTIFICATIONS = 43;

    static final String TRANSFER = ShareIdentity.EXTRA_TRANSFER;
    static final String OPEN = "dev.middleshare.TRANSFER_OPEN";
    static final String SEND_READY = "dev.middleshare.TRANSFER_SEND";

    private ShareSheetUi ui;
    private String transferId;
    private ComponentName destination;
    private boolean resumed;
    private boolean sharing;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new ShareSheetUi(this);
        if (state != null && state.getBoolean("dispatched")) {
            finish();
            return;
        }
        TransferCoordinator coordinator = TransferCoordinator.shared(this);
        if (state != null && state.getString(TRANSFER) != null) {
            transferId = state.getString(TRANSFER);
            TransferSnapshot saved = coordinator.find(transferId);
            if (saved == null) {
                ui.showError(this, getString(R.string.transfer_missing), v -> cancelShare());
                return;
            }
            destination = saved.destination;
            ui.setDestination(this, destination);
            ui.configureVideoActions(this, v -> finish(), v -> cancelShare());
            onChanged(saved);
            return;
        }

        ShareRouter.Decision decision = ShareRouter.route(this, entry(), getIntent(), true);
        switch (decision.kind) {
            case QUALITY_CONFIRMATION:
                startActivity(decision.intent);
                finish();
                break;
            case VIDEO_TRANSFER:
                if (decision.transferId != null) {
                    transferId = decision.transferId;
                    TransferSnapshot saved = coordinator.find(transferId);
                    if (saved == null) {
                        ui.showError(
                                this, getString(R.string.transfer_missing), v -> cancelShare());
                        return;
                    }
                    destination = saved.destination;
                    ui.setDestination(this, destination);
                    ui.configureVideoActions(this, v -> finish(), v -> cancelShare());
                    onChanged(saved);
                    return;
                }
                try {
                    destination = decision.destination;
                    ui.setDestination(this, destination);
                    TransferSnapshot started =
                            coordinator.start(
                                    decision.videoLink,
                                    decision.quality,
                                    decision.formatId,
                                    decision.needsAudio,
                                    destination);
                    transferId = started.id;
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
                    ui.configureVideoActions(this, v -> finish(), v -> cancelShare());
                    onChanged(started);
                } catch (IOException error) {
                    ui.showError(this, error.getMessage(), v -> cancelShare());
                } catch (RuntimeException error) {
                    ui.showError(
                            this,
                            "The video download could not start. Please try again.",
                            v -> cancelShare());
                }
                break;
            case ERROR:
            default:
                ui.showError(this, decision.error, v -> cancelShare());
                break;
        }
    }

    protected ShareRouter.Entry entry() {
        return ShareRouter.Entry.PRIVATE_VIDEO_DOWNLOAD;
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        TransferCoordinator coordinator = TransferCoordinator.shared(this);
        coordinator.observe(this);
        TransferSnapshot current = transferId == null ? null : coordinator.find(transferId);
        if (current != null) onChanged(current);
        if (isFinishing() || current == null || sharing) return;
        if (!current.completed() && VideoNotifications.shouldRequest(this)) {
            VideoNotifications.markPrompted(this);
            requestPermissions(
                    new String[] {android.Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICATIONS);
        }
    }

    @Override
    protected void onPause() {
        resumed = false;
        TransferCoordinator.shared(this).forget(this);
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        if (transferId != null) state.putString(TRANSFER, transferId);
        state.putBoolean("dispatched", sharing);
        super.onSaveInstanceState(state);
    }

    @Override
    public void onChanged(TransferSnapshot snapshot) {
        if (!snapshot.id.equals(transferId) || snapshot.removed() || ui.isShowingError()) return;
        ui.setDestination(this, snapshot.destination != null ? snapshot.destination : destination);
        ui.progress.setText(R.string.preparing_video);
        ui.status.setText(snapshot.statusText);
        boolean determinate = snapshot.ready() || snapshot.progressPercent > 0;
        ui.setProgress(snapshot.ready() ? 100 : snapshot.progressPercent, determinate);
        if (!snapshot.completed() || !resumed || isFinishing() || sharing) return;
        if (snapshot.error != null) {
            ui.showError(this, snapshot.error, v -> cancelShare());
            return;
        }
        if (snapshot.outputs.isEmpty()) {
            ui.showError(this, "There are no files to share.", v -> cancelShare());
            return;
        }
        OutgoingShareDispatcher.Outcome outcome =
                OutgoingShareDispatcher.dispatch(
                        this,
                        snapshot.outputs,
                        destination,
                        VideoShareReceiver.callback(this, transferId),
                        REQUEST_SHARE);
        if (outcome == OutgoingShareDispatcher.Outcome.FAILED) {
            ui.showError(this, "No app is available to receive this file.", v -> cancelShare());
            return;
        }
        if (outcome == OutgoingShareDispatcher.Outcome.TARGETED) {
            TransferCoordinator.shared(this).markHandedOff(transferId);
        } else {
            destination = null;
        }
        sharing = true;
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

    private void cancelShare() {
        if (transferId != null) TransferCoordinator.shared(this).discard(transferId);
        finish();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SHARE) finish();
    }
}
