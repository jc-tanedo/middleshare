package dev.middleshare;

import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.os.Looper;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MaterialUiPreviewTest {
    private Context app;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        Settings.setFavorite(app, null);
        Settings.setTheme(app, Settings.Theme.LIGHT);
        Settings.setDynamicColor(app, false);
        Settings.setFormat(app, Settings.Format.JPEG);
        Settings.setVideoQuality(app, VideoQuality.BEST);
        for (String host : Settings.videoQualityHosts(app)) {
            Settings.clearVideoQuality(app, host);
        }
    }

    @Test
    public void renderCoreScreensDrawersAndDialogs() throws Exception {
        Settings.saveSiteQuality(app, null, "youtube.com", VideoQuality.MOBILE);

        Settings.setTheme(app, Settings.Theme.LIGHT);
        try (var mainLight = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = mainLight.get();
            activity.findViewById(R.id.help_toggle).performClick();
            UiPreviewCapture.captureFullScreen(activity, "01_main_light.png");

            activity.findViewById(R.id.paste_link).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog pasteDialog = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(pasteDialog);
            EditText input = pasteDialog.findViewById(R.id.paste_link_input);
            input.setText("https://youtu.be/dQw4w9WgXcQ?si=tracking");
            UiPreviewCapture.captureDialog(
                    activity, pasteDialog, 348, "06_popup_paste_link_light.png");
            pasteDialog.dismiss();

            activity.findViewById(R.id.site_overrides_row).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            ((AlertDialog) ShadowDialog.getLatestDialog())
                    .getButton(DialogInterface.BUTTON_POSITIVE)
                    .performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog siteEditor = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(siteEditor);
            UiPreviewCapture.captureDialog(
                    activity, siteEditor, 348, "08_popup_site_editor_light.png");
            siteEditor.dismiss();
        }

        Settings.setTheme(app, Settings.Theme.DARK);
        registerMockShareApps();
        try (var mainDark = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = mainDark.get();
            activity.findViewById(R.id.help_toggle).performClick();
            UiPreviewCapture.captureFullScreen(activity, "02_main_dark.png");

            activity.findViewById(R.id.paste_link).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog pasteError = (AlertDialog) ShadowDialog.getLatestDialog();
            EditText input = pasteError.findViewById(R.id.paste_link_input);
            input.setText("not a valid url");
            pasteError.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            UiPreviewCapture.captureDialog(
                    activity, pasteError, 348, "07_popup_paste_link_error_dark.png");
            pasteError.dismiss();

            activity.findViewById(R.id.favorite_choose).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog picker = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(picker);
            UiPreviewCapture.captureDialog(
                    activity, picker, 380, "09_popup_favorite_picker_dark.png");
            picker.dismiss();
        }

        Settings.setTheme(app, Settings.Theme.LIGHT);
        try (var shareErrLight =
                Robolectric.buildActivity(ShareActivity.class, new Intent(app, ShareActivity.class))
                        .setup()) {
            UiPreviewCapture.captureSheet(shareErrLight.get(), "03_drawer_share_error_light.png");
        }

        Settings.setTheme(app, Settings.Theme.DARK);
        try (var shareErrDark =
                Robolectric.buildActivity(ShareActivity.class, new Intent(app, ShareActivity.class))
                        .setup()) {
            UiPreviewCapture.captureSheet(shareErrDark.get(), "04_drawer_share_error_dark.png");
        }

        Intent addonIntent =
                new Intent(app, ShareActivity.class)
                        .setAction(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video");
        try (var addonSheet =
                Robolectric.buildActivity(ShareActivity.class, addonIntent).setup()) {
            AlertDialog addonDialog = (AlertDialog) ShadowDialog.getLatestDialog();
            if (addonDialog != null && addonDialog.isShowing()) addonDialog.dismiss();
            UiPreviewCapture.captureSheet(addonSheet.get(), "05_drawer_addon_needed_dark.png");
        }

        Settings.setTheme(app, Settings.Theme.LIGHT);
        try (var aboutLight = Robolectric.buildActivity(AboutActivity.class).setup()) {
            UiPreviewCapture.captureViewport(aboutLight.get(), "10_about_light.png");
        }
    }

    private void registerMockShareApps() throws Exception {
        String[][] apps = {
            {"example.chat", "example.chat.Send", "Send to Chat", "Signal"},
            {"example.notes", "example.notes.Save", "Save Note", "Notes"},
            {"example.mail", "example.mail.Compose", "New Email", "K-9 Mail"},
            {"example.social", "example.social.Post", "Share Post", "Mastodon"}
        };
        var pm = shadowOf(app.getPackageManager());
        for (String[] spec : apps) {
            ComponentName component = new ComponentName(spec[0], spec[1]);
            ActivityInfo info = pm.addActivityIfNotPresent(component);
            info.enabled = true;
            info.exported = true;
            info.nonLocalizedLabel = spec[2];
            info.applicationInfo.enabled = true;
            info.applicationInfo.nonLocalizedLabel = spec[3];
            IntentFilter filter = new IntentFilter(Intent.ACTION_SEND);
            filter.addCategory(Intent.CATEGORY_DEFAULT);
            filter.addDataType("image/png");
            pm.addIntentFilterForActivity(component, filter);
        }
    }
}
