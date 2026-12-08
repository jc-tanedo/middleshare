package dev.middleshare;

import android.app.Activity;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Shared waiting, action, and error sheet layout for ShareActivity and VideoDownloadActivity. */
final class ShareSheetUi {
    final LinearLayout page;
    final TextView progress;
    final TextView status;
    final TextView details;
    private boolean showingError;

    ShareSheetUi(Activity activity) {
        page = Ui.screen(activity);
        page.setMinimumWidth(Ui.dp(activity, 320));
        page.setMinimumHeight(Ui.dp(activity, 260));
        Ui.handle(activity, page);
        page.addView(Ui.text(activity, "MiddleShare", 14, Ui.ACCENT, true));
        Ui.gap(activity, page, 16);
        progress = Ui.text(activity, "Preparing your share…", 26, Ui.INK, true);
        progress.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(progress);
        Ui.gap(activity, page, 20);
        status = Ui.text(activity, "", 16, Ui.MUTED, false);
        status.setId(R.id.share_status);
        status.setMinLines(2);
        status.setMaxLines(2);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(status);
        Ui.gap(activity, page, 16);
        ProgressBar spinner =
                new ProgressBar(activity, null, android.R.attr.progressBarStyleLarge);
        spinner.setIndeterminate(true);
        spinner.setContentDescription(activity.getString(R.string.preparing_share_file));
        LinearLayout.LayoutParams spinnerParams = new LinearLayout.LayoutParams(-2, -2);
        spinnerParams.gravity = Gravity.CENTER_HORIZONTAL;
        page.addView(spinner, spinnerParams);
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
        page.removeAllViews();
        page.addView(Ui.text(activity, "Video add-on needed", 28, Ui.INK, true));
        page.addView(
                Ui.text(
                        activity,
                        "Install MiddleShare Video, then return here to continue sharing your"
                                + " link.",
                        16,
                        Ui.MUTED,
                        false));
        Button retry = Ui.button(activity, R.string.try_again, true);
        retry.setId(R.id.video_retry);
        retry.setOnClickListener(onRetry);
        page.addView(retry);
    }

    boolean isShowingError() {
        return showingError;
    }

    void showError(Activity activity, String message, View.OnClickListener onClose) {
        if (showingError) return;
        showingError = true;
        page.removeAllViews();
        page.addView(Ui.text(activity, "Couldn’t prepare this share", 28, Ui.INK, true));
        Ui.gap(activity, page, 16);
        page.addView(Ui.text(activity, message, 16, Ui.MUTED, false));
        Ui.gap(activity, page, 24);
        Button close = Ui.button(activity, R.string.close, false);
        close.setOnClickListener(onClose);
        page.addView(close, new LinearLayout.LayoutParams(-1, -2));
    }
}
