package dev.middleshare;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.materialswitch.MaterialSwitch;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** Behavior tests for Material 3 theming, grouped settings, and progressive disclosure. */
@RunWith(RobolectricTestRunner.class)
public class MaterialUiTest {
    private Context app;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        Settings.setFavorite(app, null);
        Settings.setTheme(app, Settings.Theme.LIGHT);
        Settings.setFormat(app, Settings.Format.JPEG);
        Settings.setVideoQuality(app, VideoQuality.BEST);
        for (String host : Settings.videoQualityHosts(app)) {
            Settings.clearVideoQuality(app, host);
        }
    }

    @Test
    public void activityExtendsAppCompatAndResolvesMaterial3ColorRoles() {
        Settings.setTheme(app, Settings.Theme.LIGHT);
        var light = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            assertTrue(light.get() instanceof AppCompatActivity);
            assertEquals(
                    0xFFF5F6F2,
                    resolveAttrColor(light.get(), android.R.attr.colorBackground));
            assertEquals(
                    0xFF146C5B,
                    resolveAttrColor(
                            light.get(), com.google.android.material.R.attr.colorPrimary));
            assertEquals(
                    0xFFFFFFFF,
                    resolveAttrColor(
                            light.get(), com.google.android.material.R.attr.colorSurface));
            assertNotEquals(
                    0,
                    resolveAttrColor(
                            light.get(),
                            com.google.android.material.R.attr.colorSurfaceContainer));
        } finally {
            light.pause().stop().destroy();
        }

        Settings.setTheme(app, Settings.Theme.DARK);
        var dark = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            assertTrue(dark.get() instanceof AppCompatActivity);
            assertEquals(
                    0xFF2E3440,
                    resolveAttrColor(dark.get(), android.R.attr.colorBackground));
            assertEquals(
                    0xFF88C0D0,
                    resolveAttrColor(
                            dark.get(), com.google.android.material.R.attr.colorPrimary));
            assertEquals(
                    0xFF3B4252,
                    resolveAttrColor(
                            dark.get(), com.google.android.material.R.attr.colorSurface));
        } finally {
            dark.pause().stop().destroy();
        }
    }

    @Test
    public void mainActivityGroupsSettingsIntoFourSectionsWithLiveSummaries() {
        Settings.saveSiteQuality(app, null, "youtube.com", VideoQuality.MOBILE);
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = controller.get();
            assertEquals(View.VISIBLE, activity.findViewById(R.id.section_addon).getVisibility());
            assertEquals(View.VISIBLE, activity.findViewById(R.id.section_app).getVisibility());
            MaterialButtonToggleGroup themeGroup = activity.findViewById(R.id.theme_group);
            assertNotNull(themeGroup);
            assertEquals(R.id.theme_light, themeGroup.getCheckedButtonId());

            if (BuildConfig.VIDEO_TOOLS) {
                assertEquals(
                        View.VISIBLE, activity.findViewById(R.id.video_downloads).getVisibility());
                return;
            }

            assertEquals(View.VISIBLE, activity.findViewById(R.id.section_sharing).getVisibility());
            assertEquals(View.VISIBLE, activity.findViewById(R.id.section_media).getVisibility());

            MaterialButtonToggleGroup formatGroup = activity.findViewById(R.id.format_group);
            assertNotNull(formatGroup);
            assertEquals(R.id.format_jpeg, formatGroup.getCheckedButtonId());
            activity.findViewById(R.id.format_png).performClick();
            assertEquals(Settings.Format.PNG, Settings.getFormat(app));

            TextView siteRow = activity.findViewById(R.id.site_overrides_row);
            assertNotNull(siteRow);
            assertTrue(siteRow.getText().toString().contains("1"));

            TextView imageQualityRow = activity.findViewById(R.id.image_quality);
            assertNotNull(imageQualityRow);
            assertEquals(Settings.ImageQuality.HIGH.label, imageQualityRow.getText().toString());
            MaterialSwitch stripSwitch = activity.findViewById(R.id.strip_metadata_switch);
            assertNotNull(stripSwitch);
            assertFalse(stripSwitch.isChecked());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void howItWorksUsesProgressiveDisclosure() {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = controller.get();
            View toggle = activity.findViewById(R.id.help_toggle);
            View content = activity.findViewById(R.id.help_content);
            assertNotNull(toggle);
            assertNotNull(content);
            assertEquals(View.GONE, content.getVisibility());

            toggle.performClick();
            assertEquals(View.VISIBLE, content.getVisibility());

            toggle.performClick();
            assertEquals(View.GONE, content.getVisibility());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private static int resolveAttrColor(Context context, int attr) {
        TypedValue out = new TypedValue();
        assertTrue(
                "Missing theme attribute " + attr,
                context.getTheme().resolveAttribute(attr, out, true));
        if (out.resourceId != 0) return context.getColor(out.resourceId);
        return out.data;
    }
}
