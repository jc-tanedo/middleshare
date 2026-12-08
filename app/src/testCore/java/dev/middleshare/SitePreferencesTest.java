package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.DialogInterface;
import android.os.Looper;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SitePreferencesTest {
    @Test
    public void siteEditorValidatesAddsRenamesAndClearsOverrides() {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = controller.get();
            TextView sites = activity.findViewById(R.id.site_overrides_row);
            assertNotNull(sites);
            assertEquals(activity.getString(R.string.site_overrides_none), sites.getText().toString());
            sites.performClick();
            ((AlertDialog) ShadowDialog.getLatestDialog())
                    .getButton(DialogInterface.BUTTON_POSITIVE)
                    .performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog editor = (AlertDialog) ShadowDialog.getLatestDialog();
            editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            assertTrue(editor.isShowing());
            assertNotNull(((EditText) editor.findViewById(R.id.video_domain)).getError());
            ((EditText) editor.findViewById(R.id.video_domain))
                    .setText("https://WWW.Example.com/video");
            ((Spinner) editor.findViewById(R.id.video_domain_quality)).setSelection(1);
            editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            assertFalse(editor.isShowing());
            assertEquals(VideoQuality.MOBILE, Settings.getVideoQuality(activity, "example.com"));
            assertEquals(activity.getString(R.string.site_overrides_one), sites.getText().toString());
            sites.performClick();
            ((AlertDialog) ShadowDialog.getLatestDialog())
                    .getListView()
                    .performItemClick(null, 0, 0);
            shadowOf(Looper.getMainLooper()).idle();
            editor = (AlertDialog) ShadowDialog.getLatestDialog();
            ((EditText) editor.findViewById(R.id.video_domain)).setText("example.net");
            editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            assertEquals(java.util.List.of("example.net"), Settings.videoQualityHosts(activity));
            assertEquals(VideoQuality.MOBILE, Settings.getVideoQuality(activity, "example.net"));
            sites.performClick();
            ((AlertDialog) ShadowDialog.getLatestDialog())
                    .getListView()
                    .performItemClick(null, 0, 0);
            shadowOf(Looper.getMainLooper()).idle();
            ((AlertDialog) ShadowDialog.getLatestDialog())
                    .getButton(DialogInterface.BUTTON_NEUTRAL)
                    .performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(Settings.videoQualityHosts(activity).isEmpty());
            assertEquals(VideoQuality.BEST, Settings.getVideoQuality(activity, "example.net"));
            assertEquals(activity.getString(R.string.site_overrides_none), sites.getText().toString());
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
