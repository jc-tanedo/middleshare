package dev.middleshare;

import android.app.Activity;
import android.content.ComponentName;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.progressindicator.LinearProgressIndicator;

/** Shared waiting, action, and error sheet layout for ShareActivity and VideoDownloadActivity. */
final class ShareSheetUi {
    final LinearLayout page;
    final TextView progress;
    final TextView status;
    final TextView details;
    final TextView destinationPill;
    final LinearProgressIndicator progressBar;
    private boolean showingError;

    ShareSheetUi(Activity activity) {
        page = Ui.screen(activity);
        page.setMinimumWidth(Ui.dp(activity, 320));
        page.setMinimumHeight(Ui.dp(activity, 260));
        Ui.handle(activity, page);
        page.addView(Ui.text(activity, "MiddleShare", 14, Ui.ACCENT, true));
        destinationPill = Ui.pill(activity, "", true);
        destinationPill.setId(R.id.share_destination_pill);
        destinationPill.setVisibility(View.GONE);
        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(-2, -2);
        pillParams.topMargin = Ui.dp(activity, 8);
        page.addView(destinationPill, pillParams);
        Ui.gap(activity, page, 12);
        progress = Ui.text(activity, "Preparing your share…", 26, Ui.INK, true);
        progress.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(progress);
        Ui.gap(activity, page, 16);
        status = Ui.text(activity, "", 16, Ui.MUTED, false);
        status.setId(R.id.share_status);
        status.setMinLines(2);
        status.setMaxLines(2);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(status);
        Ui.gap(activity, page, 16);
        progressBar = Ui.progressIndicator(activity);
        progressBar.setId(R.id.share_progress_bar);
        progressBar.setContentDescription(activity.getString(R.string.preparing_share_file));
        page.addView(progressBar, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(activity, page, 20);
        details =
                Ui.text(
                        activity,
                        activity.getString(R.string.processing_details),
                        14,
                        Ui.MUTED,
                        false);
        page.addView(details);
    }

    void setDestination(Activity activity, ComponentName destination) {
        if (destination == null) {
            destinationPill.setVisibility(View.GONE);
            return;
        }
        destinationPill.setText(
                activity.getString(R.string.sending_to, Ui.destinationLabel(activity, destination)));
        destinationPill.setVisibility(View.VISIBLE);
    }

    void setProgress(int percent, boolean determinate) {
        if (determinate) {
            int clamped = Math.max(0, Math.min(100, percent));
            if (progressBar.isIndeterminate()) progressBar.setIndeterminate(false);
            progressBar.setProgressCompat(clamped, false);
        } else if (!progressBar.isIndeterminate()) {
            progressBar.setIndeterminate(true);
        }
    }

    void configureImageActions(Activity activity, View.OnClickListener onCancel) {
        status.setVisibility(View.GONE);
        Ui.gap(activity, page, 20);
        Button cancel = Ui.button(activity, R.string.cancel, false);
        cancel.setId(R.id.share_cancel);
        cancel.setOnClickListener(onCancel);
        page.addView(cancel, new LinearLayout.LayoutParams(-1, -2));
    }

    void configureVideoActions(
            Activity activity,
            View.OnClickListener onMinimize,
            View.OnClickListener onCancel) {
        details.setText(R.string.video_processing_details);
        Ui.gap(activity, page, 20);
        LinearLayout actions = new LinearLayout(activity);
        actions.setId(R.id.download_actions);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button hide = Ui.button(activity, R.string.minimize_download, true);
        hide.setId(R.id.video_background);
        hide.setOnClickListener(onMinimize);
        actions.addView(hide, new LinearLayout.LayoutParams(0, -2, 1));
        Button cancel = Ui.button(activity, R.string.cancel, false);
        cancel.setId(R.id.share_cancel);
        cancel.setOnClickListener(onCancel);
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(0, -2, 1);
        cancelParams.setMarginStart(Ui.dp(activity, 12));
        actions.addView(cancel, cancelParams);
        page.addView(actions, new LinearLayout.LayoutParams(-1, -2));
    }

    void showAddonPrompt(
            Activity activity, View.OnClickListener onRetry) {
        showAddonPrompt(activity, onRetry, null);
    }

    void showAddonPrompt(
            Activity activity,
            View.OnClickListener onRetry,
            View.OnClickListener onShareCleanLink) {
        page.removeAllViews();
        page.addView(Ui.text(activity, "Video add-on needed", 28, Ui.INK, true));
        Ui.gap(activity, page, 12);
        page.addView(
                Ui.text(
                        activity,
                        "Install MiddleShare Video, then return here to continue sharing your"
                                + " link.",
                        16,
                        Ui.MUTED,
                        false));
        Ui.gap(activity, page, 20);
        Button retry = Ui.button(activity, R.string.try_again, true);
        retry.setId(R.id.video_retry);
        retry.setOnClickListener(onRetry);
        page.addView(retry, new LinearLayout.LayoutParams(-1, -2));
        if (onShareCleanLink != null) {
            Ui.gap(activity, page, 8);
            Button clean = Ui.button(activity, R.string.share_clean_link, false);
            clean.setId(R.id.share_clean_link);
            clean.setOnClickListener(onShareCleanLink);
            page.addView(clean, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    boolean isShowingError() {
        return showingError;
    }

    void showError(Activity activity, String message, View.OnClickListener onClose) {
        showError(activity, message, onClose, null, null);
    }

    void showError(
            Activity activity,
            String message,
            View.OnClickListener onClose,
            View.OnClickListener onRetry,
            View.OnClickListener onShareCleanLink) {
        if (showingError) return;
        showingError = true;
        page.removeAllViews();
        page.addView(Ui.text(activity, "Couldn’t prepare this share", 28, Ui.INK, true));
        Ui.gap(activity, page, 16);
        page.addView(Ui.text(activity, message, 16, Ui.MUTED, false));
        Ui.gap(activity, page, 24);
        if (onRetry != null) {
            Button retry = Ui.button(activity, R.string.try_again, true);
            retry.setId(R.id.video_retry);
            retry.setOnClickListener(onRetry);
            page.addView(retry, new LinearLayout.LayoutParams(-1, -2));
            Ui.gap(activity, page, 8);
        }
        if (onShareCleanLink != null) {
            Button clean = Ui.button(activity, R.string.share_clean_link, false);
            clean.setId(R.id.share_clean_link);
            clean.setOnClickListener(onShareCleanLink);
            page.addView(clean, new LinearLayout.LayoutParams(-1, -2));
            Ui.gap(activity, page, 8);
        }
        Button close = Ui.button(activity, R.string.close, false);
        close.setOnClickListener(onClose);
        page.addView(close, new LinearLayout.LayoutParams(-1, -2));
    }
}
