package dev.middleshare;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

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
    private LinearLayout listContainer;
    private View emptyView;
    private ExecutorService ioExecutor;
    private SharedFile pendingSaveFile;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(page, new ViewGroup.LayoutParams(-1, -2));

        Ui.toolbarScreen(this, getString(R.string.view_downloads), scroll, this::finish);

        page.addView(
                Ui.text(
                        this,
                        getString(R.string.transfer_channel_description),
                        Ui.Type.BODY_MEDIUM,
                        Ui.MUTED));
        Ui.gap(this, page, 14);

        Ui.Callout emptyCallout =
                Ui.callout(
                        this,
                        page,
                        R.id.transfers_empty,
                        R.drawable.ic_download,
                        getString(R.string.no_downloads),
                        getString(R.string.no_downloads_detail),
                        Ui.Tone.NEUTRAL);
        emptyView = emptyCallout.card;

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        page.addView(listContainer, new LinearLayout.LayoutParams(-1, -2));
    }

    @Override
    protected void onResume() {
        super.onResume();
        rows.clear();
        listContainer.removeAllViews();
        TransferCoordinator coordinator = TransferCoordinator.shared(this);
        var transfers = coordinator.recover();
        emptyView.setVisibility(transfers.isEmpty() ? View.VISIBLE : View.GONE);
        for (TransferSnapshot snapshot : transfers) {
            rows.put(snapshot.id, new TransferRow(listContainer, snapshot, coordinator));
        }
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
        private final TextView statusPill;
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

            LinearLayout headerRow = new LinearLayout(VideoTransfersActivity.this);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            status =
                    Ui.text(
                            VideoTransfersActivity.this,
                            snapshot.statusText,
                            Ui.Type.TITLE_MEDIUM,
                            Ui.INK);
            LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(0, -2, 1f);
            statusParams.setMarginEnd(Ui.dp(VideoTransfersActivity.this, 8));
            headerRow.addView(status, statusParams);

            statusPill = Ui.pill(VideoTransfersActivity.this, "", Ui.Tone.NEUTRAL, 0);
            statusPill.setId(R.id.transfer_status_pill);
            headerRow.addView(statusPill);
            card.addView(headerRow, new LinearLayout.LayoutParams(-1, -2));

            detail = Ui.text(VideoTransfersActivity.this, "", Ui.Type.BODY_SMALL, Ui.MUTED);
            detail.setId(R.id.transfer_detail);
            LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
            detailParams.topMargin = Ui.dp(VideoTransfersActivity.this, 4);
            card.addView(detail, detailParams);

            progressBar = Ui.progressIndicator(VideoTransfersActivity.this);
            progressBar.setId(R.id.transfer_progress_bar);
            LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, -2);
            progressParams.topMargin = Ui.dp(VideoTransfersActivity.this, 12);
            card.addView(progressBar, progressParams);

            retry =
                    Ui.button(
                            VideoTransfersActivity.this,
                            R.string.try_again,
                            Ui.ButtonStyle.FILLED);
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
                            Ui.snackbar(
                                    VideoTransfersActivity.this,
                                    error.getMessage() == null
                                            ? getString(R.string.transfer_interrupted)
                                            : error.getMessage());
                        }
                    });
            LinearLayout.LayoutParams primaryParams = new LinearLayout.LayoutParams(-1, -2);
            primaryParams.topMargin = Ui.dp(VideoTransfersActivity.this, 14);
            card.addView(retry, primaryParams);

            open =
                    Ui.button(
                            VideoTransfersActivity.this,
                            R.string.view_downloads,
                            Ui.ButtonStyle.FILLED,
                            R.drawable.ic_share);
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
            LinearLayout.LayoutParams openParams = new LinearLayout.LayoutParams(-1, -2);
            openParams.topMargin = Ui.dp(VideoTransfersActivity.this, 14);
            card.addView(open, openParams);

            save =
                    Ui.button(
                            VideoTransfersActivity.this,
                            R.string.transfer_save,
                            Ui.ButtonStyle.TONAL,
                            R.drawable.ic_download);
            save.setId(R.id.transfer_save);
            LinearLayout.LayoutParams secondaryParams = new LinearLayout.LayoutParams(-1, -2);
            secondaryParams.topMargin = Ui.dp(VideoTransfersActivity.this, 8);
            save.setOnClickListener(
                    v -> {
                        TransferSnapshot current = coordinator.find(snapshot.id);
                        if (current != null && current.ready()) {
                            saveTransferFile(current.outputs.get(0));
                        }
                    });
            card.addView(save, secondaryParams);

            edit =
                    Ui.button(
                            VideoTransfersActivity.this,
                            R.string.trim_or_fit,
                            Ui.ButtonStyle.OUTLINED,
                            R.drawable.ic_tune);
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
            LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(-1, -2);
            editParams.topMargin = Ui.dp(VideoTransfersActivity.this, 8);
            card.addView(edit, editParams);

            Button discard =
                    Ui.button(
                            VideoTransfersActivity.this,
                            R.string.transfer_discard,
                            Ui.ButtonStyle.ERROR_TEXT,
                            R.drawable.ic_delete);
            discard.setId(R.id.transfer_discard);
            discard.setOnClickListener(v -> coordinator.discard(snapshot.id));
            LinearLayout.LayoutParams discardParams = new LinearLayout.LayoutParams(-1, -2);
            discardParams.topMargin = Ui.dp(VideoTransfersActivity.this, 4);
            card.addView(discard, discardParams);

            render(snapshot);
        }

        void render(TransferSnapshot snapshot) {
            visible = !snapshot.removed();
            status.setText(snapshot.statusText);
            updateStatusPill(snapshot);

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
            ((View) card.getParent()).setVisibility(visible ? View.VISIBLE : View.GONE);
        }

        private void updateStatusPill(TransferSnapshot snapshot) {
            switch (snapshot.state) {
                case QUEUED:
                    Ui.stylePill(
                            VideoTransfersActivity.this,
                            statusPill,
                            getString(R.string.transfer_status_queued),
                            Ui.Tone.INFO,
                            0);
                    break;
                case RUNNING:
                    Ui.stylePill(
                            VideoTransfersActivity.this,
                            statusPill,
                            getString(R.string.transfer_status_downloading),
                            Ui.Tone.ACCENT,
                            R.drawable.ic_download);
                    break;
                case READY:
                    Ui.stylePill(
                            VideoTransfersActivity.this,
                            statusPill,
                            getString(R.string.transfer_status_ready),
                            Ui.Tone.ACCENT,
                            R.drawable.ic_check);
                    break;
                case FAILED:
                default:
                    Ui.stylePill(
                            VideoTransfersActivity.this,
                            statusPill,
                            getString(R.string.transfer_status_failed),
                            Ui.Tone.ERROR,
                            R.drawable.ic_error);
                    break;
            }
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
                                                    Ui.snackbar(
                                                            this,
                                                            getString(
                                                                    R.string.saved_to_device,
                                                                    folder)));
                                } catch (IOException error) {
                                    runOnUiThread(
                                            () ->
                                                    Ui.snackbar(
                                                            this, getString(R.string.save_failed)));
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
            Ui.snackbar(this, getString(R.string.save_failed));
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
                                                    Ui.snackbar(
                                                            this,
                                                            getString(R.string.saved_generic)));
                                } catch (IOException error) {
                                    runOnUiThread(
                                            () ->
                                                    Ui.snackbar(
                                                            this, getString(R.string.save_failed)));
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
