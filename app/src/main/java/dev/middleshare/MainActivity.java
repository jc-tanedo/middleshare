package dev.middleshare;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButtonToggleGroup;

public final class MainActivity extends ThemedActivity {
    private static final int REQUEST_IMAGE = 10;

    private TextView siteOverridesRow;
    private Runnable refreshAddon;

    @Override
    public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        LinearLayout page = Ui.screen(this);
        addBrand(page);
        if (BuildConfig.VIDEO_TOOLS) {
            showVideoAddon(page);
            return;
        }
        addSharingSection(page);
        addMediaSection(page);
        addAddonSection(page);
        addAppInfoSection(page);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (siteOverridesRow != null) refreshSiteOverridesLabel();
        if (refreshAddon != null) refreshAddon.run();
    }

    private void addBrand(LinearLayout page) {
        LinearLayout brand = new LinearLayout(this);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_brand_mark);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams markParams =
                new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44));
        markParams.setMarginEnd(Ui.dp(this, 12));
        brand.addView(mark, markParams);
        brand.addView(
                Ui.text(
                        this,
                        BuildConfig.VIDEO_TOOLS ? "MiddleShare Video" : "MiddleShare",
                        26,
                        Ui.INK,
                        true));
        page.addView(brand);
        Ui.gap(this, page, 10);
        page.addView(Ui.text(this, "A smoother way to share.", 16, Ui.MUTED, false));
        Ui.gap(this, page, 24);
    }

    private void addSharingSection(LinearLayout page) {
        LinearLayout sharing = Ui.sectionGroup(this, page, R.id.section_sharing, R.string.section_sharing);
        FavoritePreferences.addToSection(this, sharing);
        Ui.divider(this, sharing);
        Button pick = Ui.button(this, R.string.try_image, true);
        pick.setOnClickListener(v -> launchImagePicker());
        sharing.addView(pick, new LinearLayout.LayoutParams(-1, -2));
    }

    private void launchImagePicker() {
        Intent intent =
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(intent, REQUEST_IMAGE);
        } catch (android.content.ActivityNotFoundException e) {
            Ui.dialog(this)
                    .setMessage(R.string.image_picker_unavailable)
                    .setPositiveButton("OK", null)
                    .show();
        }
    }

    private void addMediaSection(LinearLayout page) {
        LinearLayout media = Ui.sectionGroup(this, page, R.id.section_media, R.string.section_media);
        LinearLayout formatHeader = new LinearLayout(this);
        formatHeader.setOrientation(LinearLayout.HORIZONTAL);
        formatHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView formatTitle = Ui.text(this, getString(R.string.format_title), 17, Ui.INK, true);
        formatHeader.addView(formatTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        Settings.Format currentFormat = Settings.getFormat(this);
        TextView rule = Ui.pill(this, getString(R.string.processor_rule, currentFormat.name()), true);
        formatHeader.addView(rule);
        media.addView(formatHeader);
        Ui.gap(this, media, 6);
        media.addView(Ui.text(this, getString(R.string.format_subtitle), 13, Ui.MUTED, false));
        Ui.gap(this, media, 12);

        MaterialButtonToggleGroup formatGroup =
                Ui.toggleGroup(
                        this,
                        R.id.format_group,
                        new int[] {R.id.format_jpeg, R.id.format_png},
                        new String[] {
                            getString(R.string.format_jpeg), getString(R.string.format_png)
                        });
        formatGroup.check(
                currentFormat == Settings.Format.JPEG ? R.id.format_jpeg : R.id.format_png);
        formatGroup.addOnButtonCheckedListener(
                (group, checkedId, isChecked) -> {
                    if (!isChecked) return;
                    Settings.Format selected =
                            checkedId == R.id.format_jpeg
                                    ? Settings.Format.JPEG
                                    : Settings.Format.PNG;
                    Settings.setFormat(this, selected);
                    rule.setText(getString(R.string.processor_rule, selected.name()));
                    rule.announceForAccessibility("Default saved: " + selected.name());
                });
        media.addView(formatGroup, new LinearLayout.LayoutParams(-1, -2));

        Ui.divider(this, media);

        TextView[] qualitySubtitle = new TextView[1];
        qualitySubtitle[0] =
                Ui.actionRow(
                        this,
                        media,
                        R.id.video_quality,
                        getString(R.string.default_video_quality),
                        Settings.getVideoQuality(this).label,
                        v -> showQualityDialog(qualitySubtitle[0]));

        Ui.divider(this, media);

        siteOverridesRow =
                Ui.actionRow(
                        this,
                        media,
                        R.id.site_overrides_row,
                        getString(R.string.site_overrides_title),
                        "",
                        v -> SitePreferences.show(this, this::refreshSiteOverridesLabel));
        refreshSiteOverridesLabel();
    }

    private void showQualityDialog(TextView subtitle) {
        VideoQuality[] options = VideoQuality.values();
        String[] labels =
                java.util.Arrays.stream(options).map(q -> q.label).toArray(String[]::new);
        int selected = Settings.getVideoQuality(this).ordinal();
        Ui.dialog(this)
                .setTitle(R.string.default_video_quality)
                .setSingleChoiceItems(
                        labels,
                        selected,
                        (dialog, which) -> {
                            VideoQuality picked = options[which];
                            Settings.setVideoQuality(this, picked);
                            subtitle.setText(picked.label);
                            dialog.dismiss();
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void refreshSiteOverridesLabel() {
        int count = Settings.videoQualityHosts(this).size();
        String summary;
        if (count == 0) summary = getString(R.string.site_overrides_none);
        else if (count == 1) summary = getString(R.string.site_overrides_one);
        else summary = getString(R.string.site_overrides_many, count);
        siteOverridesRow.setText(summary);
    }

    private void addAddonSection(LinearLayout page) {
        LinearLayout addon = Ui.sectionGroup(this, page, R.id.section_addon, R.string.section_addon);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(
                Ui.text(this, "Video links", 17, Ui.INK, true),
                new LinearLayout.LayoutParams(0, -2, 1f));
        TextView badge = Ui.pill(this, "", true);
        badge.setId(R.id.addon_status_badge);
        top.addView(badge);
        addon.addView(top);
        Ui.gap(this, addon, 6);
        addon.addView(
                Ui.text(
                        this,
                        "Download a video, then send it straight to another app. Up to 256 MB per"
                                + " video.",
                        13,
                        Ui.MUTED,
                        false));
        Ui.gap(this, addon, 14);

        Button openTools = Ui.button(this, R.string.video_tools, false);
        openTools.setId(R.id.video_downloads);
        openTools.setOnClickListener(
                v -> {
                    Intent launch =
                            getPackageManager().getLaunchIntentForPackage(VideoAddon.PACKAGE);
                    if (launch != null) startActivity(launch);
                    else VideoAddon.downloads(this);
                });
        addon.addView(openTools, new LinearLayout.LayoutParams(-1, -2));

        Button getAddon = Ui.button(this, R.string.video_releases, false);
        getAddon.setOnClickListener(v -> VideoAddon.downloads(this));
        addon.addView(getAddon, new LinearLayout.LayoutParams(-1, -2));

        refreshAddon =
                () -> {
                    boolean installed = VideoAddon.available(this);
                    badge.setText(
                            installed
                                    ? R.string.addon_status_installed
                                    : R.string.addon_status_missing);
                    badge.setBackground(
                            Ui.shape(
                                    this,
                                    installed
                                            ? R.color.accent_container
                                            : R.color.surface_container_high,
                                    999));
                    badge.setTextColor(
                            getColor(installed ? R.color.on_accent_container : R.color.muted));
                    openTools.setVisibility(installed ? View.VISIBLE : View.GONE);
                    getAddon.setVisibility(installed ? View.GONE : View.VISIBLE);
                };
        refreshAddon.run();
    }

    private void addAppInfoSection(LinearLayout page) {
        LinearLayout appInfo = Ui.sectionGroup(this, page, R.id.section_app, R.string.section_app);
        appInfo.addView(Ui.text(this, getString(R.string.appearance_title), 16, Ui.INK, true));
        Ui.gap(this, appInfo, 10);
        MaterialButtonToggleGroup themeGroup =
                Ui.toggleGroup(
                        this,
                        R.id.theme_group,
                        new int[] {R.id.theme_system, R.id.theme_light, R.id.theme_dark},
                        new String[] {
                            getString(R.string.appearance_system),
                            getString(R.string.appearance_light),
                            getString(R.string.appearance_dark)
                        });
        Settings.Theme currentTheme = Settings.getTheme(this);
        themeGroup.check(themeButtonId(currentTheme));
        themeGroup.addOnButtonCheckedListener(
                (group, checkedId, isChecked) -> {
                    if (!isChecked) return;
                    Settings.Theme selected = themeForButtonId(checkedId);
                    if (selected != Settings.getTheme(this)) {
                        Settings.setTheme(this, selected);
                        recreate();
                    }
                });
        appInfo.addView(themeGroup, new LinearLayout.LayoutParams(-1, -2));

        Ui.divider(this, appInfo);

        addHelpDisclosure(appInfo);

        Ui.divider(this, appInfo);

        Button about = Ui.button(this, R.string.about_button, false);
        about.setId(R.id.about_button);
        about.setOnClickListener(v -> startActivity(new Intent(this, AboutActivity.class)));
        appInfo.addView(about, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addHelpDisclosure(LinearLayout appInfo) {
        LinearLayout header = new LinearLayout(this);
        header.setId(R.id.help_toggle);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClickable(true);
        header.setFocusable(true);
        header.setMinimumHeight(Ui.dp(this, 52));
        header.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(Ui.text(this, getString(R.string.help_title), 15, Ui.INK, true));
        TextView hint = Ui.text(this, getString(R.string.help_subtitle), 13, Ui.MUTED, false);
        labels.addView(hint);
        header.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.ic_chevron_down);
        chevron.setColorFilter(getColor(Ui.MUTED));
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(chevron, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        appInfo.addView(header);

        LinearLayout content = new LinearLayout(this);
        content.setId(R.id.help_content);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setVisibility(View.GONE);
        content.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 4));
        content.addView(Ui.text(this, getString(R.string.help_details), 13, Ui.MUTED, false));
        appInfo.addView(content);

        header.setOnClickListener(
                v -> {
                    boolean expand = content.getVisibility() != View.VISIBLE;
                    content.setVisibility(expand ? View.VISIBLE : View.GONE);
                    chevron.setRotation(expand ? 180f : 0f);
                    hint.setText(
                            expand ? R.string.help_subtitle_expanded : R.string.help_subtitle);
                });
    }

    private void showVideoAddon(LinearLayout page) {
        LinearLayout addon = Ui.sectionGroup(this, page, R.id.section_addon, R.string.section_addon);
        LinearLayout badgeRow = new LinearLayout(this);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView badge = Ui.pill(this, getString(R.string.addon_status_builtin), true);
        badge.setId(R.id.addon_status_badge);
        badgeRow.addView(badge);
        addon.addView(badgeRow);
        Ui.gap(this, addon, 12);
        Ui.heading(this, addon, "Ready for video", "Your video tools are installed.");
        addon.addView(
                Ui.text(
                        this,
                        "Share a video link to the main MiddleShare app to download it and choose a"
                                + " destination. Keep both apps installed.",
                        15,
                        Ui.MUTED,
                        false));
        Ui.gap(this, addon, 14);
        Button downloads = Ui.button(this, R.string.view_downloads, true);
        downloads.setId(R.id.video_downloads);
        downloads.setOnClickListener(
                v ->
                        startActivity(
                                new Intent()
                                        .setClassName(
                                                this,
                                                ShareIdentity.VIDEO_TRANSFERS_ACTIVITY_CLASS)));
        addon.addView(downloads, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(this, addon, 8);
        Button notifications = Ui.button(this, R.string.transfer_notification_settings, false);
        notifications.setOnClickListener(
                v ->
                        startActivity(
                                new Intent(
                                                android.provider.Settings
                                                        .ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(
                                                android.provider.Settings.EXTRA_APP_PACKAGE,
                                                getPackageName())));
        addon.addView(notifications, new LinearLayout.LayoutParams(-1, -2));

        addAppInfoSection(page);
    }

    private static int themeButtonId(Settings.Theme theme) {
        switch (theme) {
            case LIGHT:
                return R.id.theme_light;
            case DARK:
                return R.id.theme_dark;
            case SYSTEM:
            default:
                return R.id.theme_system;
        }
    }

    private static Settings.Theme themeForButtonId(int buttonId) {
        if (buttonId == R.id.theme_light) return Settings.Theme.LIGHT;
        if (buttonId == R.id.theme_dark) return Settings.Theme.DARK;
        return Settings.Theme.SYSTEM;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_IMAGE
                && resultCode == RESULT_OK
                && data != null
                && data.getData() != null) {
            Intent share =
                    new Intent(this, ShareActivity.class)
                            .setAction(Intent.ACTION_SEND)
                            .setType("image/*")
                            .putExtra(Intent.EXTRA_STREAM, data.getData())
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            share.setClipData(android.content.ClipData.newRawUri("Image", data.getData()));
            startActivity(share);
        }
    }
}
