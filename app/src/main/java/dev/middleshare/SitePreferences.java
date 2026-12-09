package dev.middleshare;

import android.app.Activity;
import android.content.DialogInterface;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;

import androidx.appcompat.app.AlertDialog;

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
        var builder = Ui.dialog(activity).setTitle(R.string.site_preferences);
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
        form.addView(
                Ui.text(
                        activity,
                        "This site's quality overrides your default. Other sites keep using the"
                                + " default.",
                        14,
                        Ui.MUTED,
                        false));
        Ui.gap(activity, form, 16);
        EditText domain = new EditText(activity);
        domain.setId(R.id.video_domain);
        domain.setSingleLine(true);
        domain.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        domain.setHint(R.string.domain_hint);
        domain.setTextColor(activity.getColor(R.color.ink));
        domain.setHintTextColor(activity.getColor(R.color.muted));
        domain.setContentDescription("Website domain");
        Ui.field(activity, domain);
        if (existingHost != null) domain.setText(existingHost);
        form.addView(domain);
        Ui.gap(activity, form, 12);
        String[] optionLabels = new String[SITE_QUALITIES.length + 1];
        for (int i = 0; i < SITE_QUALITIES.length; i++) {
            optionLabels[i] = SITE_QUALITIES[i].label;
        }
        optionLabels[SITE_QUALITIES.length] = activity.getString(R.string.site_clean_link_only);
        Spinner quality = Ui.picker(activity, optionLabels, "Site video quality");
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
        form.addView(quality);
        var builder =
                Ui.dialog(activity)
                        .setTitle(existingHost == null ? R.string.add_site : R.string.edit_site)
                        .setView(form)
                        .setPositiveButton(R.string.save, null)
                        .setNegativeButton(R.string.cancel, null);
        if (existingHost != null)
            builder.setNeutralButton(
                    R.string.remove,
                    (d, which) -> {
                        Settings.clearVideoQuality(activity, existingHost);
                        notifyChanged();
                    });
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(
                d ->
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
                                                domain.setError(error.getMessage());
                                            }
                                        }));
        dialog.show();
    }

    private void notifyChanged() {
        if (onChanged != null) onChanged.run();
    }
}
