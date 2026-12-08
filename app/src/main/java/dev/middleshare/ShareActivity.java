package dev.middleshare;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.IOException;
import java.util.List;

public class ShareActivity extends SheetActivity implements ConversionJob.Listener {
    private static final int REQUEST_SHARE = 20;

    private ConversionJob job;
    private TextView progress;
    private TextView status;
    private TextView details;
    private LinearLayout page;
    private boolean showingError;
    private String pendingLink;
    private ComponentName destination;
    private boolean resumed;
    private boolean sharing;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            String saved = state.getString("favorite");
            destination = saved == null ? null : ComponentName.unflattenFromString(saved);
        }
        if (state == null) destination = initialDestination();
        page = Ui.screen(this);
        page.setMinimumWidth(Ui.dp(this, 320));
        page.setMinimumHeight(Ui.dp(this, 260));
        Ui.handle(this, page);
        page.addView(Ui.text(this, "MiddleShare", 14, Ui.ACCENT, true));
        Ui.gap(this, page, 16);
        progress = Ui.text(this, "Preparing your share…", 26, Ui.INK, true);
        progress.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(progress);
        Ui.gap(this, page, 20);
        status = Ui.text(this, "", 16, Ui.MUTED, false);
        status.setId(R.id.share_status);
        status.setMinLines(2);
        status.setMaxLines(2);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(status);
        Ui.gap(this, page, 16);
        ProgressBar spinner = new ProgressBar(this, null, android.R.attr.progressBarStyleLarge);
        spinner.setIndeterminate(true);
        spinner.setContentDescription(getString(R.string.preparing_share_file));
        LinearLayout.LayoutParams spinnerParams = new LinearLayout.LayoutParams(-2, -2);
        spinnerParams.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        page.addView(spinner, spinnerParams);
        Ui.gap(this, page, 20);
        details = Ui.text(this, getString(R.string.processing_details), 14, Ui.MUTED, false);
        page.addView(details);
        if (state != null && state.getBoolean("dispatched")) {
            finish();
            return;
        }
        boolean startedDirectVideo = false;
        Object retained = getLastNonConfigurationInstance();
        if (retained instanceof ConversionJob) {
            job = (ConversionJob) retained;
        } else if (handlesVideoTransferDirectly()) {
            try {
                String link = SharedLink.read(getIntent());
                VideoQuality quality =
                        VideoQuality.parse(getIntent().getStringExtra(VideoAddon.QUALITY));
                if (link != null && !isVideoDownloadConfirmed()) {
                    redirectToQualityPicker(link, quality);
                    return;
                }
                initVideoTransfer(
                        link,
                        quality,
                        getIntent().getStringExtra(VideoAddon.FORMAT),
                        getIntent().getBooleanExtra(VideoAddon.AUDIO, false));
                startedDirectVideo = true;
            } catch (IOException e) {
                showError(e.getMessage());
            } catch (RuntimeException e) {
                showError(
                        "The shared payload is invalid. Please try sharing the image or video link"
                                + " again.");
            }
        } else {
            try {
                String link = SharedLink.read(getIntent());
                if (link != null && !BuildConfig.VIDEO_TOOLS) {
                    pendingLink = link;
                    handOffVideo();
                    return;
                }
                VideoQuality quality =
                        VideoQuality.parse(getIntent().getStringExtra(VideoAddon.QUALITY));
                if (link != null && BuildConfig.VIDEO_TOOLS && !isVideoDownloadConfirmed()) {
                    redirectToQualityPicker(link, quality);
                    return;
                }
                job =
                        new ConversionJob(
                                getApplicationContext(),
                                ShareIntents.read(getIntent()),
                                Settings.getFormat(this));
            } catch (IOException e) {
                showError(e.getMessage());
            } catch (RuntimeException e) {
                showError(
                        "The shared payload is invalid. Please try sharing the image or video link"
                                + " again.");
            }
        }
        if (showingError) return;
        if (startedDirectVideo) details.setText(R.string.video_processing_details);
        else status.setVisibility(android.view.View.GONE);
        Ui.gap(this, page, 20);
        Button cancel = Ui.button(this, R.string.cancel, false);
        cancel.setId(R.id.share_cancel);
        cancel.setOnClickListener(v -> cancelShare());
        if (startedDirectVideo) {
            LinearLayout actions = new LinearLayout(this);
            actions.setId(R.id.download_actions);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            Button hide = Ui.button(this, R.string.minimize_download, true);
            hide.setId(R.id.video_background);
            hide.setOnClickListener(v -> finish());
            actions.addView(hide, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(0, -2, 1);
            cancelParams.setMarginStart(Ui.dp(this, 12));
            actions.addView(cancel, cancelParams);
            page.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        } else page.addView(cancel, new LinearLayout.LayoutParams(-1, -2));
    }

    private void redirectToQualityPicker(String link, VideoQuality quality) {
        Intent next =
                new Intent()
                        .setClassName(this, "dev.middleshare.VideoQualityActivity")
                        .putExtra(Intent.EXTRA_TEXT, link)
                        .putExtra(VideoAddon.QUALITY, quality.name());
        ComponentName trusted = trustedVideoDestination();
        if (trusted != null) next.putExtra(VideoAddon.DESTINATION, trusted.flattenToString());
        startActivity(next);
        finish();
    }

    protected boolean handlesVideoTransferDirectly() {
        return false;
    }

    protected void initVideoTransfer(
            String link, VideoQuality quality, String format, boolean audio) throws IOException {}

    protected void onResumeVideoTransfer() {}

    protected void onPauseVideoTransfer() {}

    protected ComponentName selectedDestination() {
        return destination;
    }

    protected ComponentName initialDestination() {
        return null;
    }

    protected ComponentName trustedVideoDestination() {
        return null;
    }

    protected boolean isResumedForDispatch() {
        return resumed && !isFinishing() && !sharing && !showingError;
    }

    protected boolean isSharingActive() {
        return sharing;
    }

    protected void setProgressText(String text) {
        if (progress != null) progress.setText(text);
    }

    protected void setStatusText(String text) {
        if (status != null) status.setText(text);
    }

    protected void shareDispatched(boolean handedOffDirectly) {}

    protected Intent shareChooser(List<SharedFile> outputs) {
        return ShareIntents.chooser(this, outputs);
    }

    protected void cancelShare() {
        if (job != null) job.cancel();
        finish();
    }

    protected Intent videoHandoff(String link) {
        return VideoAddon.share(this, link);
    }

    /** Only the non-exported video download activity can bypass quality confirmation. */
    protected boolean isVideoDownloadConfirmed() {
        return false;
    }

    private void handOffVideo() {
        if (VideoAddon.available(this)) {
            try {
                startActivity(videoHandoff(pendingLink));
                finish();
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                /* Offer reinstall. */
            }
        }
        page.removeAllViews();
        page.addView(Ui.text(this, "Video add-on needed", 28, Ui.INK, true));
        page.addView(
                Ui.text(
                        this,
                        "Install MiddleShare Video, then return here to continue sharing your"
                                + " link.",
                        16,
                        Ui.MUTED,
                        false));
        Button retry = Ui.button(this, R.string.try_again, true);
        retry.setId(R.id.video_retry);
        retry.setOnClickListener(v -> handOffVideo());
        page.addView(retry);
        VideoAddon.prompt(this, this::handOffVideo);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (job != null) job.attach(this);
        if (handlesVideoTransferDirectly()) onResumeVideoTransfer();
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (job != null) job.detach(this);
        if (handlesVideoTransferDirectly()) onPauseVideoTransfer();
        super.onPause();
    }

    @Override
    public Object onRetainNonConfigurationInstance() {
        return job;
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("dispatched", sharing || (job != null && job.dispatched));
        state.putString("favorite", destination == null ? null : destination.flattenToString());
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onDestroy() {
        if (job != null) {
            job.detach(this);
            if (!isChangingConfigurations()) job.cancel();
        }
        super.onDestroy();
    }

    @Override
    public void onProgress(int current, int total) {
        progress.setText(
                total > 1
                        ? getString(R.string.preparing_batch, current, total)
                        : getString(R.string.preparing_image));
    }

    @Override
    public void onComplete(ConversionJob result) {
        if (result.dispatched || !isResumedForDispatch()) return;
        if (result.error != null) {
            showError(result.error);
            return;
        }
        if (result.outputs.isEmpty()) {
            showError("There are no files to share.");
            return;
        }
        if (dispatchOutputs(result.outputs, false)) {
            result.dispatched = true;
        }
    }

    protected boolean dispatchOutputs(
            List<SharedFile> outputs, boolean retainPendingOnChooser) {
        if (destination != null) {
            Intent targeted = ShareDestinations.outgoing(this, outputs, destination);
            if (targeted != null) {
                try {
                    startActivityForResult(targeted, REQUEST_SHARE);
                    sharing = true;
                    shareDispatched(true);
                    return true;
                } catch (ActivityNotFoundException | SecurityException ignored) {
                    // The app may have changed since the user selected it.
                }
            }
            destination = null;
            android.widget.Toast.makeText(
                            this,
                            R.string.destination_unavailable,
                            android.widget.Toast.LENGTH_LONG)
                    .show();
        }
        try {
            startActivityForResult(shareChooser(outputs), REQUEST_SHARE);
            sharing = true;
            shareDispatched(!retainPendingOnChooser);
            return !retainPendingOnChooser;
        } catch (ActivityNotFoundException | SecurityException e) {
            showError("No app is available to receive this file.");
            return false;
        }
    }

    protected void showError(String message) {
        if (showingError) return;
        showingError = true;
        page.removeAllViews();
        page.addView(Ui.text(this, "Couldn’t prepare this share", 28, Ui.INK, true));
        Ui.gap(this, page, 16);
        page.addView(Ui.text(this, message, 16, Ui.MUTED, false));
        Ui.gap(this, page, 24);
        Button close = Ui.button(this, R.string.close, false);
        close.setOnClickListener(v -> cancelShare());
        page.addView(close, new LinearLayout.LayoutParams(-1, -2));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SHARE) finish();
    }
}
