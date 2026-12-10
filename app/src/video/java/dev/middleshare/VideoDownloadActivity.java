package dev.middleshare;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Private Share Entry shell for confirmed or resumed video Transfers. */
public class VideoDownloadActivity extends SheetActivity
        implements TransferCoordinator.Observer {
    private static final int REQUEST_SHARE = 20;
    private static final int REQUEST_CREATE_DOCUMENT = 21;
    private static final int REQUEST_NOTIFICATIONS = 43;

    static final String EDIT_BEFORE_SHARE = "dev.middleshare.EDIT_BEFORE_SHARE";
    static final String TRANSFER = ShareIdentity.EXTRA_TRANSFER;
    static final String OPEN = "dev.middleshare.TRANSFER_OPEN";
    static final String SEND_READY = "dev.middleshare.TRANSFER_SEND";
    static final String SAVE_READY = "dev.middleshare.TRANSFER_SAVE";

    private ShareSheetUi ui;
    private String transferId;
    private ComponentName destination;
    private SharedFile pendingSaveFile;
    private ExecutorService ioExecutor;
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
        if (SAVE_READY.equals(getIntent().getAction())) {
            transferId = getIntent().getStringExtra(TRANSFER);
            TransferSnapshot ready = transferId == null ? null : coordinator.find(transferId);
            if (ready == null || !ready.ready()) {
                ui.showError(
                        this,
                        ready != null && ready.error != null
                                ? ready.error
                                : getString(R.string.transfer_missing),
                        v -> cancelShare());
                return;
            }
            saveReadyFile(ready.outputs.get(0));
            return;
        }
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
                                    destination,
                                    getIntent().getBooleanExtra(EDIT_BEFORE_SHARE, false));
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
        ui.progress.setText(
                snapshot.queued() ? R.string.transfer_queued_title : R.string.preparing_video);
        ui.status.setText(snapshot.statusText);
        boolean determinate =
                snapshot.ready() || (!snapshot.queued() && snapshot.progressPercent > 0);
        ui.setProgress(snapshot.ready() ? 100 : snapshot.progressPercent, determinate);
        if (!snapshot.completed() || !resumed || isFinishing() || sharing) return;
        if (snapshot.error != null) {
            TransferCoordinator coordinator = TransferCoordinator.shared(this);
            String sourceUrl = coordinator.sourceUrlFor(transferId);
            android.view.View.OnClickListener onRetry =
                    snapshot.canRetry ? v -> retryTransfer(coordinator) : null;
            android.view.View.OnClickListener onClean =
                    sourceUrl == null ? null : v -> shareCleanLink(sourceUrl);
            ui.showError(this, snapshot.error, v -> cancelShare(), onRetry, onClean);
            return;
        }
        if (snapshot.outputs.isEmpty()) {
            ui.showError(this, "There are no files to share.", v -> cancelShare());
            return;
        }
        if (snapshot.editBeforeShare && !snapshot.isAudio()) {
            sharing = true;
            startActivity(VideoEditorActivity.forTransfer(this, snapshot));
            finish();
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

    private void retryTransfer(TransferCoordinator coordinator) {
        try {
            TransferSnapshot restarted = coordinator.retry(transferId);
            startForegroundService(
                    new Intent(this, VideoDownloadService.class)
                            .setAction(VideoDownloadService.START)
                            .putExtra(TRANSFER, restarted.id));
            startActivity(
                    new Intent(this, VideoDownloadActivity.class)
                            .setAction(OPEN)
                            .putExtra(TRANSFER, restarted.id));
            finish();
        } catch (IOException | RuntimeException error) {
            Toast.makeText(
                            this,
                            error.getMessage() == null
                                    ? getString(R.string.transfer_interrupted)
                                    : error.getMessage(),
                            Toast.LENGTH_LONG)
                    .show();
            finish();
        }
    }

    private void shareCleanLink(String sourceUrl) {
        if (!OutgoingShareDispatcher.dispatchText(this, LinkCleaner.clean(sourceUrl), 0)) {
            Toast.makeText(this, R.string.no_share_app, Toast.LENGTH_LONG).show();
        }
        finish();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SHARE) {
            finish();
        } else if (requestCode == REQUEST_CREATE_DOCUMENT) {
            SharedFile file = pendingSaveFile;
            pendingSaveFile = null;
            Uri targetUri = resultCode == RESULT_OK && data != null ? data.getData() : null;
            if (file == null || targetUri == null) {
                finish();
                return;
            }
            var app = getApplicationContext();
            ensureIoExecutor()
                    .execute(
                            () -> {
                                try {
                                    DeviceSaver.copyToUri(app, file, targetUri);
                                    runOnUiThread(
                                            () -> {
                                                Toast.makeText(
                                                                this,
                                                                R.string.saved_generic,
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                                finish();
                                            });
                                } catch (IOException error) {
                                    runOnUiThread(
                                            () -> {
                                                Toast.makeText(
                                                                this,
                                                                R.string.save_failed,
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                                finish();
                                            });
                                }
                            });
        }
    }

    private ExecutorService ensureIoExecutor() {
        if (ioExecutor == null) ioExecutor = Executors.newSingleThreadExecutor();
        return ioExecutor;
    }

    private void saveReadyFile(SharedFile file) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var app = getApplicationContext();
            ensureIoExecutor()
                    .execute(
                            () -> {
                                try {
                                    String folder = DeviceSaver.save(app, file);
                                    runOnUiThread(
                                            () -> {
                                                Toast.makeText(
                                                                this,
                                                                getString(
                                                                        R.string.saved_to_device,
                                                                        folder),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                                finish();
                                            });
                                } catch (IOException error) {
                                    runOnUiThread(
                                            () -> {
                                                Toast.makeText(
                                                                this,
                                                                R.string.save_failed,
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                                finish();
                                            });
                                }
                            });
            return;
        }
        pendingSaveFile = file;
        try {
            startActivityForResult(
                    DeviceSaver.createDocumentIntent(file, System.currentTimeMillis()),
                    REQUEST_CREATE_DOCUMENT);
        } catch (ActivityNotFoundException error) {
            pendingSaveFile = null;
            Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        if (ioExecutor != null) ioExecutor.shutdownNow();
        super.onDestroy();
    }
}
