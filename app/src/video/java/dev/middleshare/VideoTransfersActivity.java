package dev.middleshare;

import android.content.Intent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.LinkedHashMap;
import java.util.Map;

/** Pending transfers remain reachable when notifications are denied or dismissed. */
public final class VideoTransfersActivity extends ThemedActivity
        implements TransferCoordinator.Observer {
    private final Map<String, TransferRow> rows = new LinkedHashMap<>();
    private TextView emptyView;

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
        private final LinearProgressIndicator progressBar;
        private final Button open;
        boolean visible = true;

        TransferRow(
                LinearLayout page,
                TransferSnapshot snapshot,
                TransferCoordinator coordinator) {
            card = Ui.card(VideoTransfersActivity.this, page);
            status = Ui.text(VideoTransfersActivity.this, snapshot.statusText, 18, Ui.INK, true);
            card.addView(status);
            Ui.gap(VideoTransfersActivity.this, card, 10);
            progressBar = Ui.progressIndicator(VideoTransfersActivity.this);
            progressBar.setId(R.id.transfer_progress_bar);
            card.addView(progressBar, new LinearLayout.LayoutParams(-1, -2));
            Ui.gap(VideoTransfersActivity.this, card, 12);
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
            open.setText(snapshot.ready() ? R.string.transfer_send : R.string.view_downloads);
            card.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }
}
