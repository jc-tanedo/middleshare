package dev.middleshare;

import android.app.Activity;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.textfield.TextInputLayout;

/** Owns the site preference dialogs; persistent settings remain in Settings. */
final class SitePreferences {
    private static final VideoQuality[] SITE_QUALITIES =
            java.util.Arrays.stream(VideoQuality.values())
                    .filter(q -> q != VideoQuality.CUSTOM)
                    .toArray(VideoQuality[]::new);

    private final Activity activity;
    private final Runnable onChanged;

    private SitePreferences(Activity activity, Runnable onChanged) {
        this.activity = activity;
        this.onChanged = onChanged;
    }

    static void show(Activity activity) {
        show(activity, null);
    }

    static void show(Activity activity, Runnable onChanged) {
        new SitePreferences(activity, onChanged).showSites();
    }

    private void showSites() {
        java.util.List<String> hosts = Settings.videoQualityHosts(activity);
        String[] labels =
                hosts.stream()
                        .map(
                                h ->
                                        h
                                                + "\n"
                                                + (Settings.isCleanLinkOnly(activity, h)
                                                        ? activity.getString(
                                                                R.string.site_clean_link_only)
                                                        : Settings.getVideoQuality(activity, h)
                                                                .label))
                        .toArray(String[]::new);
        var builder = Ui.dialog(activity, R.drawable.ic_tune).setTitle(R.string.site_preferences);
        if (hosts.isEmpty()) builder.setMessage(R.string.no_site_preferences);
        else builder.setItems(labels, (dialog, which) -> editSite(hosts.get(which)));
        builder.setPositiveButton(R.string.add_site, (dialog, which) -> editSite(null))
                .setNegativeButton(R.string.close, null)
                .show();
    }

    private void editSite(String existingHost) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(
                Ui.dp(activity, 24), Ui.dp(activity, 12), Ui.dp(activity, 24), Ui.dp(activity, 8));
        Ui.callout(
                activity,
                form,
                View.NO_ID,
                R.drawable.ic_info,
                null,
                activity.getString(R.string.site_override_note),
                Ui.Tone.NEUTRAL);
        Ui.gap(activity, form, 14);

        TextInputLayout domainLayout =
                Ui.textField(
                        activity,
                        R.id.video_domain_layout,
                        R.id.video_domain,
                        activity.getString(R.string.domain_hint),
                        null,
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText domain = domainLayout.findViewById(R.id.video_domain);
        domain.setContentDescription(activity.getString(R.string.site_domain_cd));
        if (existingHost != null) domain.setText(existingHost);
        form.addView(domainLayout, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(activity, form, 12);

        String[] optionLabels = new String[SITE_QUALITIES.length + 1];
        for (int i = 0; i < SITE_QUALITIES.length; i++) {
            optionLabels[i] = SITE_QUALITIES[i].label;
        }
        optionLabels[SITE_QUALITIES.length] = activity.getString(R.string.site_clean_link_only);
        Spinner quality =
                Ui.picker(
                        activity, optionLabels, activity.getString(R.string.site_quality_cd));
        quality.setId(R.id.video_domain_quality);
        if (existingHost != null) {
            if (Settings.isCleanLinkOnly(activity, existingHost)) {
                quality.setSelection(SITE_QUALITIES.length);
            } else {
                VideoQuality saved = Settings.getVideoQuality(activity, existingHost);
                for (int i = 0; i < SITE_QUALITIES.length; i++)
                    if (SITE_QUALITIES[i] == saved) quality.setSelection(i);
            }
        }
        form.addView(quality, new LinearLayout.LayoutParams(-1, -2));

        var builder =
                Ui.dialog(activity, R.drawable.ic_tune)
                        .setTitle(existingHost == null ? R.string.add_site : R.string.edit_site)
                        .setView(form)
                        .setPositiveButton(R.string.save, null)
                        .setNegativeButton(R.string.cancel, null);
        if (existingHost != null) {
            builder.setNeutralButton(
                    R.string.remove,
                    (d, which) -> {
                        Settings.clearVideoQuality(activity, existingHost);
                        notifyChanged();
                    });
        }
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(
                d -> {
                    Button remove = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
                    if (remove != null) remove.setTextColor(Ui.color(activity, Ui.ERROR));
                    dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                            .setOnClickListener(
                                    v -> {
                                        try {
                                            int pos = quality.getSelectedItemPosition();
                                            if (pos == SITE_QUALITIES.length) {
                                                Settings.saveSiteCleanLinkOnly(
                                                        activity,
                                                        existingHost,
                                                        domain.getText().toString());
                                            } else {
                                                Settings.saveSiteQuality(
                                                        activity,
                                                        existingHost,
                                                        domain.getText().toString(),
                                                        SITE_QUALITIES[pos]);
                                            }
                                            notifyChanged();
                                            dialog.dismiss();
                                        } catch (IllegalArgumentException error) {
                                            domainLayout.setError(error.getMessage());
                                        }
                                    });
                });
        dialog.show();
    }

    private void notifyChanged() {
        if (onChanged != null) onChanged.run();
    }
}
