package dev.middleshare;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.textfield.TextInputLayout;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends ThemedActivity {
    private static final int REQUEST_IMAGE = 10;
    private static final int REQUEST_SAVE_IMAGE = 11;
    private static final int REQUEST_CREATE_IMAGE_DOCUMENT = 12;

    private TextView siteOverridesRow;
    private Runnable refreshAddon;
    private ExecutorService saveExecutor;
    private SharedFile pendingSaveImage;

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
        if (!BuildConfig.VIDEO_TOOLS) FavoriteShortcuts.sync(this);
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
                new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48));
        markParams.setMarginEnd(Ui.dp(this, 14));
        brand.addView(mark, markParams);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(
                Ui.text(
                        this,
                        getString(R.string.app_name),
                        Ui.Type.HEADLINE_SMALL,
                        Ui.INK));
        titles.addView(
                Ui.text(this, getString(R.string.brand_tagline), Ui.Type.BODY_MEDIUM, Ui.MUTED));
        brand.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(brand);
        Ui.gap(this, page, 20);
    }

    private void addSharingSection(LinearLayout page) {
        LinearLayout sharing =
                Ui.sectionGroup(this, page, R.id.section_sharing, R.string.section_sharing);
        FavoritePreferences.addToSection(this, sharing);
        Ui.divider(this, sharing);
        Button pick = Ui.button(this, R.string.try_image, Ui.ButtonStyle.FILLED, R.drawable.ic_image);
        pick.setOnClickListener(v -> launchImagePicker(REQUEST_IMAGE));
        sharing.addView(pick, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(this, sharing, 8);
        Button saveImage =
                Ui.button(this, R.string.save_image, Ui.ButtonStyle.TONAL, R.drawable.ic_download);
        saveImage.setId(R.id.save_image);
        saveImage.setOnClickListener(v -> launchImagePicker(REQUEST_SAVE_IMAGE));
        sharing.addView(saveImage, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(this, sharing, 8);
        Button pasteLink =
                Ui.button(this, R.string.paste_link, Ui.ButtonStyle.TONAL, R.drawable.ic_link);
        pasteLink.setId(R.id.paste_link);
        pasteLink.setOnClickListener(v -> showPasteLinkDialog());
        sharing.addView(pasteLink, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showPasteLinkDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(Ui.dp(this, 24), Ui.dp(this, 12), Ui.dp(this, 24), Ui.dp(this, 8));

        TextInputLayout inputLayout =
                Ui.textField(
                        this,
                        R.id.paste_link_layout,
                        R.id.paste_link_input,
                        getString(R.string.paste_link_hint),
                        getString(R.string.paste_link_helper),
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText input = inputLayout.findViewById(R.id.paste_link_input);

        String prefilled = clipboardVideoLink();
        if (prefilled != null) input.setText(prefilled);
        form.addView(inputLayout, new LinearLayout.LayoutParams(-1, -2));

        AlertDialog dialog =
                Ui.dialog(this, R.drawable.ic_link)
                        .setTitle(R.string.paste_link_title)
                        .setView(form)
                        .setPositiveButton(R.string.continue_action, null)
                        .setNeutralButton(R.string.share_clean_link, null)
                        .setNegativeButton(R.string.cancel, null)
                        .create();
        dialog.setOnShowListener(
                d -> {
                    dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                            .setOnClickListener(
                                    v -> {
                                        try {
                                            String parsed =
                                                    ShareRouter.parseVideoLink(input.getText());
                                            dialog.dismiss();
                                            startActivity(
                                                    new Intent(this, ShareActivity.class)
                                                            .setAction(Intent.ACTION_SEND)
                                                            .setType("text/plain")
                                                            .putExtra(Intent.EXTRA_TEXT, parsed));
                                        } catch (IOException error) {
                                            inputLayout.setError(error.getMessage());
                                        }
                                    });
                    dialog.getButton(DialogInterface.BUTTON_NEUTRAL)
                            .setOnClickListener(
                                    v -> {
                                        try {
                                            String parsed =
                                                    ShareRouter.parseVideoLink(input.getText());
                                            dialog.dismiss();
                                            String cleaned = LinkCleaner.clean(parsed);
                                            if (!OutgoingShareDispatcher.dispatchText(
                                                    this, cleaned, 0)) {
                                                Ui.snackbar(this, getString(R.string.no_share_app));
                                            }
                                        } catch (IOException error) {
                                            inputLayout.setError(error.getMessage());
                                        }
                                    });
                });
        dialog.show();
    }

    private String clipboardVideoLink() {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        if (clipboard == null || !clipboard.hasPrimaryClip()) return null;
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return null;
        CharSequence text = clip.getItemAt(0).coerceToText(this);
        return ShareRouter.extractVideoLinkOrNull(text);
    }

    private void launchImagePicker(int requestCode) {
        Intent intent =
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(intent, requestCode);
        } catch (android.content.ActivityNotFoundException e) {
            Ui.dialog(this, R.drawable.ic_error)
                    .setTitle(R.string.image_picker_unavailable_title)
                    .setMessage(R.string.image_picker_unavailable)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
        }
    }

    private void addMediaSection(LinearLayout page) {
        LinearLayout media =
                Ui.sectionGroup(this, page, R.id.section_media, R.string.section_media);
        LinearLayout formatHeader = new LinearLayout(this);
        formatHeader.setOrientation(LinearLayout.HORIZONTAL);
        formatHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView formatTitle = Ui.text(this, getString(R.string.format_title), Ui.Type.TITLE_MEDIUM, Ui.INK);
        formatHeader.addView(formatTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        Settings.Format currentFormat = Settings.getFormat(this);
        TextView rule =
                Ui.pill(
                        this,
                        getString(R.string.processor_rule, currentFormat.name()),
                        Ui.Tone.ACCENT,
                        0);
        formatHeader.addView(rule);
        media.addView(formatHeader);
        Ui.gap(this, media, 6);
        media.addView(
                Ui.text(this, getString(R.string.format_subtitle), Ui.Type.BODY_MEDIUM, Ui.MUTED));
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
                    Ui.stylePill(
                            this,
                            rule,
                            getString(R.string.processor_rule, selected.name()),
                            Ui.Tone.ACCENT,
                            0);
                    rule.announceForAccessibility("Default saved: " + selected.name());
                });
        media.addView(formatGroup, new LinearLayout.LayoutParams(-1, -2));

        Ui.divider(this, media);

        TextView[] imageQualitySubtitle = new TextView[1];
        imageQualitySubtitle[0] =
                Ui.actionRow(
                        this,
                        media,
                        R.id.image_quality,
                        getString(R.string.image_quality_title),
                        Settings.getImageQuality(this).label,
                        v -> showImageQualityDialog(imageQualitySubtitle[0]));

        Ui.divider(this, media);

        Ui.switchRow(
                this,
                media,
                R.id.strip_metadata_switch,
                getString(R.string.strip_metadata_title),
                getString(R.string.strip_metadata_subtitle),
                Settings.isStripMetadata(this),
                (button, checked) -> Settings.setStripMetadata(this, checked));

        Ui.divider(this, media);

        Ui.switchRow(
                this,
                media,
                R.id.preserve_animated_webp_switch,
                getString(R.string.preserve_animated_webp_title),
                getString(R.string.preserve_animated_webp_subtitle),
                Settings.isPreserveAnimatedWebp(this),
                (button, checked) -> Settings.setPreserveAnimatedWebp(this, checked));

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

    private void showImageQualityDialog(TextView subtitle) {
        Settings.ImageQuality[] options = Settings.ImageQuality.values();
        String[] labels =
                java.util.Arrays.stream(options).map(q -> q.label).toArray(String[]::new);
        int selected = Settings.getImageQuality(this).ordinal();
        Ui.dialog(this, R.drawable.ic_image)
                .setTitle(R.string.image_quality_title)
                .setSingleChoiceItems(
                        labels,
                        selected,
                        (dialog, which) -> {
                            Settings.ImageQuality picked = options[which];
                            Settings.setImageQuality(this, picked);
                            subtitle.setText(picked.label);
                            dialog.dismiss();
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showQualityDialog(TextView subtitle) {
        VideoQuality[] options = VideoQuality.values();
        String[] labels =
                java.util.Arrays.stream(options).map(q -> q.label).toArray(String[]::new);
        int selected = Settings.getVideoQuality(this).ordinal();
        Ui.dialog(this, R.drawable.ic_tune)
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
        LinearLayout addon =
                Ui.sectionGroup(this, page, R.id.section_addon, R.string.section_addon);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(
                Ui.text(this, getString(R.string.video_links_title), Ui.Type.TITLE_MEDIUM, Ui.INK),
                new LinearLayout.LayoutParams(0, -2, 1f));
        TextView badge = Ui.pill(this, "", Ui.Tone.NEUTRAL, 0);
        badge.setId(R.id.addon_status_badge);
        top.addView(badge);
        addon.addView(top);
        Ui.gap(this, addon, 6);
        addon.addView(
                Ui.text(
                        this,
                        getString(R.string.video_links_description),
                        Ui.Type.BODY_MEDIUM,
                        Ui.MUTED));
        Ui.gap(this, addon, 14);

        Button openTools =
                Ui.button(this, R.string.video_tools, Ui.ButtonStyle.TONAL, R.drawable.ic_download);
        openTools.setId(R.id.video_downloads);
        openTools.setOnClickListener(
                v -> {
                    Intent launch =
                            getPackageManager().getLaunchIntentForPackage(VideoAddon.PACKAGE);
                    if (launch != null) startActivity(launch);
                    else VideoAddon.prompt(this, null);
                });
        addon.addView(openTools, new LinearLayout.LayoutParams(-1, -2));

        Button getAddon =
                Ui.button(
                        this,
                        R.string.install_video_title,
                        Ui.ButtonStyle.FILLED,
                        R.drawable.ic_download);
        getAddon.setOnClickListener(v -> VideoAddon.prompt(this, null));
        addon.addView(getAddon, new LinearLayout.LayoutParams(-1, -2));

        refreshAddon =
                () -> {
                    boolean installed = VideoAddon.available(this);
                    Ui.stylePill(
                            this,
                            badge,
                            getString(
                                    installed
                                            ? R.string.addon_status_installed
                                            : R.string.addon_status_missing),
                            installed ? Ui.Tone.ACCENT : Ui.Tone.NEUTRAL,
                            installed ? R.drawable.ic_check : 0);
                    openTools.setVisibility(installed ? View.VISIBLE : View.GONE);
                    getAddon.setVisibility(installed ? View.GONE : View.VISIBLE);
                };
        refreshAddon.run();
    }

    private void addAppInfoSection(LinearLayout page) {
        LinearLayout appInfo = Ui.sectionGroup(this, page, R.id.section_app, R.string.section_app);
        appInfo.addView(
                Ui.text(this, getString(R.string.appearance_title), Ui.Type.TITLE_MEDIUM, Ui.INK));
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

        if (Settings.isDynamicColorAvailable()) {
            Ui.divider(this, appInfo);
            Ui.switchRow(
                    this,
                    appInfo,
                    R.id.dynamic_color_switch,
                    getString(R.string.dynamic_color_title),
                    getString(R.string.dynamic_color_subtitle),
                    Settings.isDynamicColor(this),
                    (button, checked) -> {
                        if (checked != Settings.isDynamicColor(this)) {
                            Settings.setDynamicColor(this, checked);
                            recreate();
                        }
                    });
        }

        Ui.divider(this, appInfo);

        addHelpDisclosure(appInfo);

        Ui.divider(this, appInfo);

        Button about =
                Ui.button(this, R.string.about_button, Ui.ButtonStyle.OUTLINED, R.drawable.ic_info);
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
        header.setMinimumHeight(Ui.dp(this, 56));
        header.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        header.setBackground(
                new RippleDrawable(Ui.rippleColor(this), null, Ui.shapeAttr(this, Ui.INK, 12)));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(Ui.text(this, getString(R.string.help_title), Ui.Type.TITLE_MEDIUM, Ui.INK));
        TextView hint =
                Ui.text(this, getString(R.string.help_subtitle), Ui.Type.BODY_MEDIUM, Ui.MUTED);
        labels.addView(hint);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1f);
        labelParams.setMarginEnd(Ui.dp(this, 12));
        header.addView(labels, labelParams);

        ImageView chevron = new ImageView(this);
        chevron.setImageDrawable(Ui.tintedIcon(this, R.drawable.ic_chevron_down, Ui.MUTED));
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(chevron, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        appInfo.addView(header, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout content = new LinearLayout(this);
        content.setId(R.id.help_content);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setVisibility(View.GONE);
        content.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        Ui.callout(
                this,
                content,
                View.NO_ID,
                R.drawable.ic_info,
                null,
                getString(R.string.help_details),
                Ui.Tone.INFO);
        appInfo.addView(content, new LinearLayout.LayoutParams(-1, -2));

        header.setOnClickListener(
                v -> {
                    boolean expand = content.getVisibility() != View.VISIBLE;
                    content.setVisibility(expand ? View.VISIBLE : View.GONE);
                    chevron.animate().rotation(expand ? 180f : 0f).setDuration(200).start();
                    hint.setText(
                            expand ? R.string.help_subtitle_expanded : R.string.help_subtitle);
                });
    }

    private void showVideoAddon(LinearLayout page) {
        LinearLayout addon =
                Ui.sectionGroup(this, page, R.id.section_addon, R.string.section_addon);
        LinearLayout badgeRow = new LinearLayout(this);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView badge =
                Ui.pill(
                        this,
                        getString(R.string.addon_status_builtin),
                        Ui.Tone.ACCENT,
                        R.drawable.ic_check);
        badge.setId(R.id.addon_status_badge);
        badgeRow.addView(badge);
        addon.addView(badgeRow);
        Ui.gap(this, addon, 12);
        Ui.heading(
                this,
                addon,
                getString(R.string.ready_for_video_title),
                getString(R.string.ready_for_video_subtitle));
        Ui.callout(
                this,
                addon,
                View.NO_ID,
                R.drawable.ic_info,
                null,
                getString(R.string.ready_for_video_body),
                Ui.Tone.ACCENT);
        Ui.gap(this, addon, 16);
        Button downloads =
                Ui.button(
                        this, R.string.view_downloads, Ui.ButtonStyle.FILLED, R.drawable.ic_download);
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
        Button notifications =
                Ui.button(
                        this,
                        R.string.transfer_notification_settings,
                        Ui.ButtonStyle.OUTLINED,
                        R.drawable.ic_tune);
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
            share.setClipData(ClipData.newRawUri("Image", data.getData()));
            startActivity(share);
        } else if (requestCode == REQUEST_SAVE_IMAGE
                && resultCode == RESULT_OK
                && data != null
                && data.getData() != null) {
            saveConvertedImage(data.getData());
        } else if (requestCode == REQUEST_CREATE_IMAGE_DOCUMENT) {
            finishLegacyImageSave(
                    resultCode == RESULT_OK && data != null ? data.getData() : null);
        }
    }

    private ExecutorService ensureSaveExecutor() {
        if (saveExecutor == null) saveExecutor = Executors.newSingleThreadExecutor();
        return saveExecutor;
    }

    private void saveConvertedImage(Uri sourceUri) {
        var app = getApplicationContext();
        ImageProcessor.Options options = ImageProcessor.Options.fromSettings(this);
        ensureSaveExecutor()
                .execute(
                        () -> {
                            SharedFile processed = null;
                            try {
                                processed = ImageProcessor.process(app, sourceUri, options);
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    String folder = DeviceSaver.save(app, processed);
                                    processed.file.delete();
                                    runOnUiThread(
                                            () ->
                                                    Ui.snackbar(
                                                            this,
                                                            getString(
                                                                    R.string.saved_to_device,
                                                                    folder)));
                                } else {
                                    SharedFile ready = processed;
                                    runOnUiThread(
                                            () -> {
                                                if (isFinishing() || isDestroyed()) {
                                                    ready.file.delete();
                                                    return;
                                                }
                                                if (pendingSaveImage != null) {
                                                    pendingSaveImage.file.delete();
                                                }
                                                pendingSaveImage = ready;
                                                try {
                                                    startActivityForResult(
                                                            DeviceSaver.createDocumentIntent(
                                                                    ready,
                                                                    System.currentTimeMillis()),
                                                            REQUEST_CREATE_IMAGE_DOCUMENT);
                                                } catch (android.content.ActivityNotFoundException
                                                        error) {
                                                    ready.file.delete();
                                                    pendingSaveImage = null;
                                                    Ui.snackbar(
                                                            this, getString(R.string.save_failed));
                                                }
                                            });
                                }
                            } catch (IOException | RuntimeException | OutOfMemoryError error) {
                                if (processed != null) processed.file.delete();
                                String message =
                                        error.getMessage() == null
                                                ? getString(R.string.save_failed)
                                                : error.getMessage();
                                runOnUiThread(() -> Ui.snackbar(this, message));
                            }
                        });
    }

    private void finishLegacyImageSave(Uri targetUri) {
        SharedFile file = pendingSaveImage;
        pendingSaveImage = null;
        if (file == null) return;
        if (targetUri == null) {
            file.file.delete();
            return;
        }
        var app = getApplicationContext();
        ensureSaveExecutor()
                .execute(
                        () -> {
                            try {
                                DeviceSaver.copyToUri(app, file, targetUri);
                                runOnUiThread(
                                        () -> Ui.snackbar(this, getString(R.string.saved_generic)));
                            } catch (IOException error) {
                                runOnUiThread(
                                        () -> Ui.snackbar(this, getString(R.string.save_failed)));
                            } finally {
                                file.file.delete();
                            }
                        });
    }

    @Override
    protected void onDestroy() {
        if (saveExecutor != null) saveExecutor.shutdownNow();
        if (!isChangingConfigurations() && pendingSaveImage != null) {
            pendingSaveImage.file.delete();
            pendingSaveImage = null;
        }
        super.onDestroy();
    }
}
