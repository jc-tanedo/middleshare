package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButtonToggleGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CoreSettingsTest {
    @Test
    public void videoQualityDefaultAndCustomChoicePersistWithoutAnyFormatLookup() {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            assertEquals(VideoQuality.BEST, Settings.getVideoQuality(controller.get()));
            controller.get().findViewById(R.id.video_quality).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            dialog.getListView().performItemClick(null, VideoQuality.CUSTOM.ordinal(), 0);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(VideoQuality.CUSTOM, Settings.getVideoQuality(controller.get()));
            controller.recreate();
            TextView summary = controller.get().findViewById(R.id.video_quality);
            assertEquals(VideoQuality.CUSTOM.label, summary.getText().toString());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void formatPersistsAcrossScreenRecreation() {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = controller.get();
            activity.findViewById(R.id.format_png).performClick();
            assertEquals(Settings.Format.PNG, Settings.getFormat(activity));
            controller.recreate();
            MaterialButtonToggleGroup group = controller.get().findViewById(R.id.format_group);
            assertEquals(R.id.format_png, group.getCheckedButtonId());
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
