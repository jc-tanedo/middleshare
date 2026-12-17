package dev.middleshare;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.core.widget.TextViewCompat;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.radiobutton.MaterialRadioButton;

/** The format lookup starts only when Custom becomes the selected option. */
public class VideoQualityActivity extends SheetActivity implements VideoExtractor.FormatLookupListener {
    private static final int REQUEST_NOTIFICATIONS = 42;

    interface FormatLookupFactory {
        VideoExtractor.FormatLookup start(android.content.Context context, String link);
    }

    private static FormatLookupFactory lookupFactoryForTest;

    static void setLookupFactoryForTest(FormatLookupFactory factory) {
        lookupFactoryForTest = factory;
    }

    private String link;
    private boolean notificationPrompted;
    private VideoQuality quality = VideoQuality.BEST;
    private VideoExtractor.FormatLookup lookup;
    private Ui.Callout formatCallout;
    private TextView status;
    private Spinner formats;
    private MaterialCardView optionsCard;
    private MaterialCheckBox rememberSite;
    private MaterialCheckBox editBeforeShare;
    private Button download;
    private String host;
    private int selectedFormat;

    private static final class Retained {
        final VideoExtractor.FormatLookup lookup;
        final VideoQuality quality;
        final int selected;

        Retained(VideoExtractor.FormatLookup lookup, VideoQuality quality, int selected) {
            this.lookup = lookup;
            this.quality = quality;
            this.selected = selected;
        }
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        link = getIntent().getStringExtra(Intent.EXTRA_TEXT);
        if (link == null || !link.startsWith("https://") && !link.startsWith("http://")) {
            finish();
            return;
        }
        host = Settings.videoHost(link);
        quality = VideoQuality.parse(getIntent().getStringExtra(VideoAddon.QUALITY));
        if (state != null) {
            quality = VideoQuality.parse(state.getString("quality"));
            selectedFormat = state.getInt("selected");
        }
        if (getLastCustomNonConfigurationInstance() instanceof Retained) {
            Retained retained = (Retained) getLastCustomNonConfigurationInstance();
            lookup = retained.lookup;
            quality = retained.quality;
            selectedFormat = retained.selected;
        }
        LinearLayout page = Ui.sheetScreen(this);
        page.setMinimumWidth(Ui.dp(this, 320));
        page.setMinimumHeight(Ui.dp(this, 320));
        Ui.dragHandle(this, page, this::finish);

        page.addView(
                Ui.text(
                        this,
                        getString(R.string.share_video_title),
                        Ui.Type.HEADLINE_SMALL,
                        Ui.INK));
        Ui.gap(this, page, 8);
        TextView hostPill =
                Ui.pill(this, host == null ? link : host, Ui.Tone.NEUTRAL, R.drawable.ic_link);
        hostPill.setMaxLines(1);
        hostPill.setEllipsize(TextUtils.TruncateAt.END);
        page.addView(hostPill, new LinearLayout.LayoutParams(-2, -2));
        Ui.gap(this, page, 10);

        RadioGroup choices = new RadioGroup(this);
        for (VideoQuality option : VideoQuality.values()) {
            MaterialRadioButton button = new MaterialRadioButton(this);
            button.setId(option == VideoQuality.CUSTOM ? R.id.video_custom : View.generateViewId());
            button.setTag(option);
            button.setText(option.label);
            Ui.choice(this, button);
            choices.addView(button);
            if (option == quality) choices.check(button.getId());
        }
        page.addView(choices);
        Ui.gap(this, page, 4);

        formatCallout =
                Ui.callout(
                        this,
                        page,
                        R.id.video_format_callout,
                        R.drawable.ic_info,
                        null,
                        "",
                        Ui.Tone.NEUTRAL);
        status = formatCallout.body;
        status.setId(R.id.video_format_status);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Ui.gap(this, page, 10);

        formats = new Spinner(this);
        formats.setId(R.id.video_formats);
        formats.setContentDescription(getString(R.string.available_formats_cd));
        Ui.field(this, formats);
        formats.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {
                    public void onItemSelected(
                            android.widget.AdapterView<?> parent,
                            View view,
                            int position,
                            long id) {
                        selectedFormat = position;
                    }

                    public void onNothingSelected(android.widget.AdapterView<?> parent) {}
                });
        page.addView(formats);

        optionsCard = new MaterialCardView(this);
        optionsCard.setRadius(Ui.dp(this, 16));
        optionsCard.setCardElevation(0f);
        optionsCard.setStrokeWidth(0);
        optionsCard.setCardBackgroundColor(
                Ui.color(this, com.google.android.material.R.attr.colorSurfaceContainer));
        LinearLayout optionsBody = new LinearLayout(this);
        optionsBody.setOrientation(LinearLayout.VERTICAL);
        optionsBody.setPadding(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 2));
        optionsCard.addView(optionsBody, new FrameLayout.LayoutParams(-1, -2));

        if (host != null) {
            rememberSite = new MaterialCheckBox(this);
            rememberSite.setId(R.id.video_remember_site);
            rememberSite.setText(getString(R.string.remember_for_site, host));
            TextViewCompat.setTextAppearance(rememberSite, Ui.Type.BODY_MEDIUM.styleRes);
            rememberSite.setTextColor(Ui.color(this, Ui.INK));
            rememberSite.setChecked(false);
            optionsBody.addView(rememberSite);
        }
        editBeforeShare = new MaterialCheckBox(this);
        editBeforeShare.setId(R.id.edit_before_share);
        editBeforeShare.setText(R.string.edit_before_share_label);
        TextViewCompat.setTextAppearance(editBeforeShare, Ui.Type.BODY_MEDIUM.styleRes);
        editBeforeShare.setTextColor(Ui.color(this, Ui.INK));
        optionsBody.addView(editBeforeShare);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = Ui.dp(this, 8);
        page.addView(optionsCard, cardParams);

        download =
                Ui.button(
                        this,
                        R.string.download_video,
                        Ui.ButtonStyle.FILLED,
                        R.drawable.ic_download);
        download.setId(R.id.video_download);
        download.setOnClickListener(v -> download());
        Ui.gap(this, page, 12);
        page.addView(download, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(this, page, 8);
        Button shareClean =
                Ui.button(
                        this,
                        R.string.share_clean_link,
                        Ui.ButtonStyle.TONAL,
                        R.drawable.ic_link);
        shareClean.setId(R.id.video_share_clean_link);
        shareClean.setOnClickListener(v -> shareCleanLink());
        page.addView(shareClean, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(this, page, 4);
        Button cancel = Ui.button(this, R.string.cancel, Ui.ButtonStyle.TEXT);
        cancel.setOnClickListener(v -> finish());
        page.addView(cancel, new LinearLayout.LayoutParams(-1, -2));
        choices.setOnCheckedChangeListener(
                (group, id) -> {
                    RadioButton selected = group.findViewById(id);
                    if (selected != null) {
                        quality = (VideoQuality) selected.getTag();
                        selectQuality();
                    }
                });
        // A failed Custom lookup can be retried even while its radio button stays checked.
        choices.findViewById(R.id.video_custom)
                .setOnClickListener(
                        v -> {
                            if (lookup != null && lookup.completed && lookup.error != null) {
                                lookup.cancel();
                                lookup = null;
                                selectQuality();
                            }
                        });
        selectQuality();
    }

    private void selectQuality() {
        boolean custom = quality == VideoQuality.CUSTOM;
        if (!custom && lookup != null && !lookup.completed) {
            lookup.cancel();
            lookup = null;
        }
        formats.setVisibility(custom ? View.VISIBLE : View.GONE);
        boolean hideEdit = quality.isAudioOnly();
        editBeforeShare.setVisibility(hideEdit ? View.GONE : View.VISIBLE);
        optionsCard.setVisibility(host == null && hideEdit ? View.GONE : View.VISIBLE);
        download.setText(quality.isAudioOnly() ? R.string.download_audio : R.string.download_video);
        download.setEnabled(!custom);
        formatCallout.set(
                this,
                Ui.Tone.NEUTRAL,
                R.drawable.ic_info,
                null,
                getString(custom ? R.string.video_format_loading : R.string.video_preset_hint));
        if (custom) {
            if (lookup == null) lookup = newLookup();
            lookup.attach(this);
        }
    }

    private void shareCleanLink() {
        if (rememberSite != null && rememberSite.isChecked() && host != null) {
            sendBroadcast(
                    SitePreferenceReceiver.saveCleanLinkIntent(host),
                    ShareIdentity.FAVORITE_PERMISSION);
        }
        if (!OutgoingShareDispatcher.dispatchText(this, LinkCleaner.clean(link), 0)) {
            android.widget.Toast.makeText(this, R.string.no_share_app, android.widget.Toast.LENGTH_LONG)
                    .show();
        }
        finish();
    }

    private VideoExtractor.FormatLookup newLookup() {
        return lookupFactoryForTest != null
                ? lookupFactoryForTest.start(getApplicationContext(), link)
                : new VideoExtractor(getApplicationContext()).startFormatLookup(link);
    }

    @Override
    public void ready(VideoExtractor.FormatLookup result) {
        if (isFinishing() || quality != VideoQuality.CUSTOM) return;
        if (result.error != null || result.formats == null || result.formats.isEmpty()) {
            formatCallout.set(
                    this,
                    Ui.Tone.ERROR,
                    R.drawable.ic_error,
                    null,
                    result.error == null ? getString(R.string.video_formats_empty) : result.error);
            formats.setVisibility(View.GONE);
            download.setEnabled(false);
            return;
        }
        int selected = Math.min(selectedFormat, result.formats.size() - 1);
        Ui.setPickerItems(this, formats, result.formats);
        formats.setSelection(Math.max(0, selected));
        formats.setVisibility(View.VISIBLE);
        formatCallout.set(
                this,
                Ui.Tone.ACCENT,
                R.drawable.ic_check,
                null,
                getString(R.string.video_format_hint));
        download.setEnabled(true);
    }

    private void download() {
        if (isFinishing()) return;
        Intent next =
                new Intent(this, VideoDownloadActivity.class)
                        .setAction(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, link)
                        .putExtra(VideoAddon.QUALITY, quality.name());
        if (quality == VideoQuality.CUSTOM) {
            if (lookup == null
                    || !lookup.completed
                    || lookup.formats == null
                    || lookup.error != null) return;
            int position = formats.getSelectedItemPosition();
            if (position < 0 || position >= lookup.formats.size()) return;
            VideoFormat format = lookup.formats.get(position);
            next.putExtra(VideoAddon.FORMAT, format.id)
                    .putExtra(VideoAddon.AUDIO, format.needsAudio);
        }
        next.putExtra(
                VideoDownloadActivity.EDIT_BEFORE_SHARE,
                !quality.isAudioOnly() && editBeforeShare.isChecked());
        String favorite = getIntent().getStringExtra(VideoAddon.DESTINATION);
        if (favorite != null) next.putExtra(VideoAddon.DESTINATION, favorite);
        if (VideoNotifications.shouldRequest(this) && !notificationPrompted) {
            notificationPrompted = true;
            VideoNotifications.markPrompted(this);
            requestPermissions(
                    new String[] {android.Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICATIONS);
            return;
        }
        if (rememberSite != null
                && rememberSite.isChecked()
                && host != null
                && quality != VideoQuality.CUSTOM) {
            sendBroadcast(
                    SitePreferenceReceiver.saveQualityIntent(host, quality),
                    ShareIdentity.FAVORITE_PERMISSION);
        }
        download.setEnabled(false);
        startActivity(next);
        finish();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_NOTIFICATIONS) download();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (lookup != null) lookup.attach(this);
    }

    @Override
    protected void onPause() {
        if (lookup != null) lookup.detach();
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putString("quality", quality.name());
        state.putInt("selected", selectedPosition());
        super.onSaveInstanceState(state);
    }

    private int selectedPosition() {
        return formats != null && formats.getSelectedItemPosition() >= 0
                ? formats.getSelectedItemPosition()
                : selectedFormat;
    }

    @Override
    public Object onRetainCustomNonConfigurationInstance() {
        return new Retained(lookup, quality, selectedPosition());
    }

    @Override
    protected void onDestroy() {
        if (lookup != null) {
            lookup.detach();
            if (!isChangingConfigurations()) lookup.cancel();
        }
        super.onDestroy();
    }
}
