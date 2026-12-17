package dev.middleshare;

import android.app.Activity;
import android.content.ComponentName;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.progressindicator.LinearProgressIndicator;

/** Shared waiting, action, and error sheet layout for ShareActivity and VideoDownloadActivity. */
final class ShareSheetUi {
    final LinearLayout page;
    final LinearLayout body;
    final TextView progress;
    final TextView status;
    final TextView details;
    final TextView destinationPill;
    final LinearProgressIndicator progressBar;
    private Runnable dismissAction;
    private boolean showingError;

    ShareSheetUi(Activity activity) {
        dismissAction = activity::finish;
        page = Ui.sheetScreen(activity);
        page.setMinimumWidth(Ui.dp(activity, 320));
        page.setMinimumHeight(Ui.dp(activity, 260));
        Ui.dragHandle(activity, page, () -> dismissAction.run());

        LinearLayout brandRow = new LinearLayout(activity);
        brandRow.setOrientation(LinearLayout.HORIZONTAL);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark = new ImageView(activity);
        mark.setImageResource(R.drawable.ic_brand_mark);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams markParams =
                new LinearLayout.LayoutParams(Ui.dp(activity, 20), Ui.dp(activity, 20));
        markParams.setMarginEnd(Ui.dp(activity, 8));
        brandRow.addView(mark, markParams);
        brandRow.addView(
                Ui.text(
                        activity,
                        activity.getString(R.string.app_name),
                        Ui.Type.LABEL_LARGE,
                        Ui.ACCENT));
        page.addView(brandRow);

        destinationPill = Ui.pill(activity, "", Ui.Tone.ACCENT, R.drawable.ic_share);
        destinationPill.setId(R.id.share_destination_pill);
        destinationPill.setVisibility(View.GONE);
        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(-2, -2);
        pillParams.topMargin = Ui.dp(activity, 8);
        page.addView(destinationPill, pillParams);

        Ui.gap(activity, page, 12);

        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        page.addView(body, new LinearLayout.LayoutParams(-1, -2));

        progress =
                Ui.text(
                        activity,
                        activity.getString(R.string.share_preparing_default),
                        Ui.Type.HEADLINE_SMALL,
                        Ui.INK);
        progress.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(progress);

        Ui.gap(activity, body, 8);
        status = Ui.text(activity, "", Ui.Type.BODY_MEDIUM, Ui.MUTED);
        status.setId(R.id.share_status);
        status.setMinLines(2);
        status.setMaxLines(2);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);

        Ui.gap(activity, body, 14);
        progressBar = Ui.progressIndicator(activity);
        progressBar.setId(R.id.share_progress_bar);
        progressBar.setContentDescription(activity.getString(R.string.preparing_share_file));
        body.addView(progressBar, new LinearLayout.LayoutParams(-1, -2));

        Ui.gap(activity, body, 16);
        Ui.Callout detailsCallout =
                Ui.callout(
                        activity,
                        body,
                        View.NO_ID,
                        R.drawable.ic_info,
                        null,
                        activity.getString(R.string.processing_details),
                        Ui.Tone.NEUTRAL);
        details = detailsCallout.body;
    }

    void setDestination(Activity activity, ComponentName destination) {
        if (destination == null) {
            destinationPill.setVisibility(View.GONE);
            return;
        }
        Ui.stylePill(
                activity,
                destinationPill,
                activity.getString(R.string.sending_to, Ui.destinationLabel(activity, destination)),
                Ui.Tone.ACCENT,
                R.drawable.ic_share);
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
        dismissAction = () -> onCancel.onClick(page);
        status.setVisibility(View.GONE);
        Ui.gap(activity, body, 20);
        Button cancel = Ui.button(activity, R.string.cancel, Ui.ButtonStyle.OUTLINED);
        cancel.setId(R.id.share_cancel);
        cancel.setOnClickListener(onCancel);
        body.addView(cancel, new LinearLayout.LayoutParams(-1, -2));
    }

    void configureVideoActions(
            Activity activity,
            View.OnClickListener onMinimize,
            View.OnClickListener onCancel) {
        dismissAction = () -> onMinimize.onClick(page);
        details.setText(R.string.video_processing_details);
        Ui.gap(activity, body, 20);
        LinearLayout actions = new LinearLayout(activity);
        actions.setId(R.id.download_actions);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button hide = Ui.button(activity, R.string.minimize_download, Ui.ButtonStyle.FILLED);
        hide.setId(R.id.video_background);
        hide.setOnClickListener(onMinimize);
        actions.addView(hide, new LinearLayout.LayoutParams(0, -2, 1));
        Button cancel = Ui.button(activity, R.string.cancel, Ui.ButtonStyle.OUTLINED);
        cancel.setId(R.id.share_cancel);
        cancel.setOnClickListener(onCancel);
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(0, -2, 1);
        cancelParams.setMarginStart(Ui.dp(activity, 12));
        actions.addView(cancel, cancelParams);
        body.addView(actions, new LinearLayout.LayoutParams(-1, -2));
    }

    void showAddonPrompt(Activity activity, View.OnClickListener onRetry) {
        showAddonPrompt(activity, onRetry, null);
    }

    void showAddonPrompt(
            Activity activity,
            View.OnClickListener onRetry,
            View.OnClickListener onShareCleanLink) {
        dismissAction = activity::finish;
        body.removeAllViews();
        body.addView(
                Ui.text(
                        activity,
                        activity.getString(R.string.addon_needed_title),
                        Ui.Type.HEADLINE_SMALL,
                        Ui.INK));
        Ui.gap(activity, body, 12);
        Ui.callout(
                activity,
                body,
                R.id.sheet_callout,
                R.drawable.ic_download,
                null,
                activity.getString(R.string.addon_needed_body),
                Ui.Tone.ACCENT);
        Ui.gap(activity, body, 20);
        Button retry = Ui.button(activity, R.string.try_again, Ui.ButtonStyle.FILLED);
        retry.setId(R.id.video_retry);
        retry.setOnClickListener(onRetry);
        body.addView(retry, new LinearLayout.LayoutParams(-1, -2));
        if (onShareCleanLink != null) {
            Ui.gap(activity, body, 8);
            Button clean =
                    Ui.button(
                            activity,
                            R.string.share_clean_link,
                            Ui.ButtonStyle.TONAL,
                            R.drawable.ic_link);
            clean.setId(R.id.share_clean_link);
            clean.setOnClickListener(onShareCleanLink);
            body.addView(clean, new LinearLayout.LayoutParams(-1, -2));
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
        dismissAction = () -> onClose.onClick(page);
        body.removeAllViews();
        body.addView(
                Ui.text(
                        activity,
                        activity.getString(R.string.share_error_title),
                        Ui.Type.HEADLINE_SMALL,
                        Ui.INK));
        Ui.gap(activity, body, 12);
        Ui.callout(
                activity,
                body,
                R.id.sheet_callout,
                R.drawable.ic_error,
                null,
                message,
                Ui.Tone.ERROR);
        Ui.gap(activity, body, 20);
        if (onRetry != null) {
            Button retry = Ui.button(activity, R.string.try_again, Ui.ButtonStyle.FILLED);
            retry.setId(R.id.video_retry);
            retry.setOnClickListener(onRetry);
            body.addView(retry, new LinearLayout.LayoutParams(-1, -2));
            Ui.gap(activity, body, 8);
        }
        if (onShareCleanLink != null) {
            Button clean =
                    Ui.button(
                            activity,
                            R.string.share_clean_link,
                            Ui.ButtonStyle.TONAL,
                            R.drawable.ic_link);
            clean.setId(R.id.share_clean_link);
            clean.setOnClickListener(onShareCleanLink);
            body.addView(clean, new LinearLayout.LayoutParams(-1, -2));
            Ui.gap(activity, body, 8);
        }
        Ui.ButtonStyle closeStyle =
                onRetry != null || onShareCleanLink != null
                        ? Ui.ButtonStyle.TEXT
                        : Ui.ButtonStyle.OUTLINED;
        Button close = Ui.button(activity, R.string.close, closeStyle);
        close.setOnClickListener(onClose);
        body.addView(close, new LinearLayout.LayoutParams(-1, -2));
    }
}
