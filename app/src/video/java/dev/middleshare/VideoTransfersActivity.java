package dev.middleshare;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Pending transfers remain reachable when notifications are denied or dismissed. */
public final class VideoTransfersActivity extends ThemedActivity
        implements TransferCoordinator.Observer {
    private static final int REQUEST_CREATE_DOCUMENT = 22;

    private final Map<String, TransferRow> rows = new LinkedHashMap<>();
    private TextView emptyView;
    private ExecutorService ioExecutor;
    private SharedFile pendingSaveFile;

    @Override
    protected void onResume() {
        super.onResume();
        LinearLayout page = Ui.screen(this);
        Ui.heading(
                this,
                page,
                getString(R.string.view_downloads),
                getString(R.string.transfer_channel_description));
        rows.clear();
        TransferCoordinator coordinator = TransferCoordinator.shared(this);
        var transfers = coordinator.recover();
        emptyView = Ui.text(this, getString(R.string.no_downloads), 16, Ui.MUTED, false);
        emptyView.setId(R.id.transfers_empty);
        emptyView.setVisibility(transfers.isEmpty() ? View.VISIBLE : View.GONE);
        page.addView(emptyView);
        for (TransferSnapshot snapshot : transfers) {
            rows.put(snapshot.id, new TransferRow(page, snapshot, coordinator));
        }
        Button back = Ui.button(this, R.string.back, false);
        back.setOnClickListener(v -> finish());
        page.addView(back);
        coordinator.observe(this);
    }

    @Override
    protected void onPause() {
        TransferCoordinator.shared(this).forget(this);
        super.onPause();
    }

    @Override
    public void onChanged(TransferSnapshot snapshot) {
        TransferRow row = rows.get(snapshot.id);
        if (row != null) row.render(snapshot);
        if (emptyView != null) {
            boolean anyVisible = rows.values().stream().anyMatch(r -> r.visible);
            emptyView.setVisibility(anyVisible ? View.GONE : View.VISIBLE);
        }
    }

    private final class TransferRow {
        private final LinearLayout card;
        private final TextView status;
        private final TextView detail;
        private final LinearProgressIndicator progressBar;
        private final Button retry;
        private final Button open;
        private final Button save;
        private final Button edit;
        boolean visible = true;

        TransferRow(
                LinearLayout page,
                TransferSnapshot snapshot,
                TransferCoordinator coordinator) {
            card = Ui.card(VideoTransfersActivity.this, page);
            status = Ui.text(VideoTransfersActivity.this, snapshot.statusText, 18, Ui.INK, true);
            card.addView(status);
            detail = Ui.text(VideoTransfersActivity.this, "", 13, Ui.MUTED, false);
            detail.setId(R.id.transfer_detail);
            LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
            detailParams.topMargin = Ui.dp(VideoTransfersActivity.this, 4);
            card.addView(detail, detailParams);
            Ui.gap(VideoTransfersActivity.this, card, 10);
            progressBar = Ui.progressIndicator(VideoTransfersActivity.this);
            progressBar.setId(R.id.transfer_progress_bar);
            card.addView(progressBar, new LinearLayout.LayoutParams(-1, -2));
            Ui.gap(VideoTransfersActivity.this, card, 12);
            retry = Ui.button(VideoTransfersActivity.this, R.string.try_again, true);
            retry.setId(R.id.transfer_retry);
            retry.setOnClickListener(
                    v -> {
                        try {
                            TransferSnapshot started = coordinator.retry(snapshot.id);
                            startForegroundService(
                                    new Intent(
                                                    VideoTransfersActivity.this,
                                                    VideoDownloadService.class)
                                            .setAction(VideoDownloadService.START)
                                            .putExtra(VideoDownloadActivity.TRANSFER, started.id));
                            startActivity(
                                    new Intent(
                                                    VideoTransfersActivity.this,
                                                    VideoDownloadActivity.class)
                                            .setAction(VideoDownloadActivity.OPEN)
                                            .putExtra(VideoDownloadActivity.TRANSFER, started.id));
                        } catch (IOException | RuntimeException error) {
                            Toast.makeText(
                                            VideoTransfersActivity.this,
                                            error.getMessage() == null
                                                    ? getString(R.string.transfer_interrupted)
                                                    : error.getMessage(),
                                            Toast.LENGTH_LONG)
                                    .show();
                        }
                    });
            card.addView(retry, new LinearLayout.LayoutParams(-1, -2));
            open = Ui.button(VideoTransfersActivity.this, R.string.view_downloads, true);
            open.setId(R.id.transfer_open);
            open.setOnClickListener(
                    v -> {
                        TransferSnapshot current = coordinator.find(snapshot.id);
                        boolean done = current != null ? current.completed() : snapshot.completed();
                        startActivity(
                                new Intent(
                                                VideoTransfersActivity.this,
                                                VideoDownloadActivity.class)
                                        .setAction(
                                                done
                                                        ? VideoDownloadActivity.SEND_READY
                                                        : VideoDownloadActivity.OPEN)
                                        .putExtra(VideoDownloadActivity.TRANSFER, snapshot.id));
                    });
            card.addView(open);
            save = Ui.button(VideoTransfersActivity.this, R.string.transfer_save, false);
            save.setId(R.id.transfer_save);
            LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(-1, -2);
            saveParams.topMargin = Ui.dp(VideoTransfersActivity.this, 8);
            save.setOnClickListener(
                    v -> {
                        TransferSnapshot current = coordinator.find(snapshot.id);
                        if (current != null && current.ready()) {
                            saveTransferFile(current.outputs.get(0));
                        }
                    });
            card.addView(save, saveParams);
            edit = Ui.button(VideoTransfersActivity.this, "Trim or fit to size", false);
            edit.setId(R.id.transfer_edit);
            edit.setOnClickListener(
                    v -> {
                        TransferSnapshot current = coordinator.find(snapshot.id);
                        if (current != null
                                && current.ready()
                                && current.outputs.get(0).mime.startsWith("video/"))
                            startActivity(
                                    VideoEditorActivity.forTransfer(
                                            VideoTransfersActivity.this, current));
                    });
            card.addView(edit);
            Ui.gap(VideoTransfersActivity.this, card, 8);
            Button discard =
                    Ui.button(VideoTransfersActivity.this, R.string.transfer_discard, false);
            discard.setId(R.id.transfer_discard);
            discard.setOnClickListener(v -> coordinator.discard(snapshot.id));
            card.addView(discard);
            render(snapshot);
        }

        void render(TransferSnapshot snapshot) {
            visible = !snapshot.removed();
            status.setText(snapshot.statusText);
            String summary = snapshot.summaryDetail(VideoTransfersActivity.this);
            detail.setText(summary);
            detail.setVisibility(summary.isEmpty() ? View.GONE : View.VISIBLE);
            if (snapshot.completed()) {
                progressBar.setVisibility(View.GONE);
            } else {
                progressBar.setVisibility(View.VISIBLE);
                if (snapshot.progressPercent > 0) {
                    if (progressBar.isIndeterminate()) progressBar.setIndeterminate(false);
                    progressBar.setProgressCompat(Math.min(100, snapshot.progressPercent), false);
                } else if (!progressBar.isIndeterminate()) {
                    progressBar.setIndeterminate(true);
                }
            }
            retry.setVisibility(snapshot.canRetry ? View.VISIBLE : View.GONE);
            open.setVisibility(
                    snapshot.state == TransferSnapshot.State.FAILED ? View.GONE : View.VISIBLE);
            open.setText(snapshot.ready() ? R.string.transfer_send : R.string.view_downloads);
            edit.setVisibility(
                    snapshot.ready() && snapshot.outputs.get(0).mime.startsWith("video/")
                            ? View.VISIBLE
                            : View.GONE);
            save.setVisibility(snapshot.ready() ? View.VISIBLE : View.GONE);
            card.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    private ExecutorService ensureIoExecutor() {
        if (ioExecutor == null) ioExecutor = Executors.newSingleThreadExecutor();
        return ioExecutor;
    }

    private void saveTransferFile(SharedFile file) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var app = getApplicationContext();
            ensureIoExecutor()
                    .execute(
                            () -> {
                                try {
                                    String folder = DeviceSaver.save(app, file);
                                    runOnUiThread(
                                            () ->
                                                    Toast.makeText(
                                                                    this,
                                                                    getString(
                                                                            R.string.saved_to_device,
                                                                            folder),
                                                                    Toast.LENGTH_LONG)
                                                            .show());
                                } catch (IOException error) {
                                    runOnUiThread(
                                            () ->
                                                    Toast.makeText(
                                                                    this,
                                                                    R.string.save_failed,
                                                                    Toast.LENGTH_LONG)
                                                            .show());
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
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CREATE_DOCUMENT) {
            SharedFile file = pendingSaveFile;
            pendingSaveFile = null;
            Uri targetUri = resultCode == RESULT_OK && data != null ? data.getData() : null;
            if (file == null || targetUri == null) return;
            var app = getApplicationContext();
            ensureIoExecutor()
                    .execute(
                            () -> {
                                try {
                                    DeviceSaver.copyToUri(app, file, targetUri);
                                    runOnUiThread(
                                            () ->
                                                    Toast.makeText(
                                                                    this,
                                                                    R.string.saved_generic,
                                                                    Toast.LENGTH_LONG)
                                                            .show());
                                } catch (IOException error) {
                                    runOnUiThread(
                                            () ->
                                                    Toast.makeText(
                                                                    this,
                                                                    R.string.save_failed,
                                                                    Toast.LENGTH_LONG)
                                                            .show());
                                }
                            });
        }
    }

    @Override
    protected void onDestroy() {
        if (ioExecutor != null) ioExecutor.shutdownNow();
        super.onDestroy();
    }
}
