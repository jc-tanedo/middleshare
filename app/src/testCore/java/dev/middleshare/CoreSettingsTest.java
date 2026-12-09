package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.materialswitch.MaterialSwitch;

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

    @Test
    public void imageQualityAndStripMetadataPersistAcrossRecreation() {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = controller.get();
            assertEquals(Settings.ImageQuality.HIGH, Settings.getImageQuality(activity));
            activity.findViewById(R.id.image_quality).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            dialog.getListView()
                    .performItemClick(null, Settings.ImageQuality.COMPACT.ordinal(), 0);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(Settings.ImageQuality.COMPACT, Settings.getImageQuality(activity));

            MaterialSwitch strip = activity.findViewById(R.id.strip_metadata_switch);
            assertNotNull(strip);
            assertFalse(strip.isChecked());
            strip.performClick();
            assertTrue(Settings.isStripMetadata(activity));

            MaterialSwitch animatedWebp = activity.findViewById(R.id.preserve_animated_webp_switch);
            assertNotNull(animatedWebp);
            assertTrue(animatedWebp.isChecked());
            animatedWebp.performClick();
            assertFalse(Settings.isPreserveAnimatedWebp(activity));

            controller.recreate();
            TextView qualitySummary = controller.get().findViewById(R.id.image_quality);
            assertEquals(Settings.ImageQuality.COMPACT.label, qualitySummary.getText().toString());
            MaterialSwitch recreatedStrip =
                    controller.get().findViewById(R.id.strip_metadata_switch);
            assertTrue(recreatedStrip.isChecked());
            MaterialSwitch recreatedAnim =
                    controller.get().findViewById(R.id.preserve_animated_webp_switch);
            assertFalse(recreatedAnim.isChecked());
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
