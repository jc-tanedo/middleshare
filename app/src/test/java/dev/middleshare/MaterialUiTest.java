package dev.middleshare;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Looper;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.materialswitch.MaterialSwitch;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.robolectric.Shadows.shadowOf;

/** Behavior tests for Material 3 theming, grouped settings, and progressive disclosure. */
@RunWith(RobolectricTestRunner.class)
public class MaterialUiTest {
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
    @Config(sdk = 35)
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
            assertFullMaterial3ColorRoles(light.get());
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
            assertFullMaterial3ColorRoles(dark.get());
        } finally {
            dark.pause().stop().destroy();
        }
    }

    private static void assertFullMaterial3ColorRoles(AppCompatActivity activity) {
        int primary = resolveAttrColor(activity, com.google.android.material.R.attr.colorPrimary);
        int secondary =
                resolveAttrColor(activity, com.google.android.material.R.attr.colorSecondary);
        int onSecondary =
                resolveAttrColor(activity, com.google.android.material.R.attr.colorOnSecondary);
        int tertiary = resolveAttrColor(activity, com.google.android.material.R.attr.colorTertiary);
        int tertiaryContainer =
                resolveAttrColor(
                        activity, com.google.android.material.R.attr.colorTertiaryContainer);
        int onTertiaryContainer =
                resolveAttrColor(
                        activity, com.google.android.material.R.attr.colorOnTertiaryContainer);
        int inverseSurface =
                resolveAttrColor(activity, com.google.android.material.R.attr.colorSurfaceInverse);
        int inverseOnSurface =
                resolveAttrColor(
                        activity, com.google.android.material.R.attr.colorOnSurfaceInverse);
        int inversePrimary =
                resolveAttrColor(activity, com.google.android.material.R.attr.colorPrimaryInverse);
        int surfaceDim =
                resolveAttrColor(activity, com.google.android.material.R.attr.colorSurfaceDim);
        int surfaceBright =
                resolveAttrColor(activity, com.google.android.material.R.attr.colorSurfaceBright);
        int scrim =
                resolveAttrColor(activity, com.google.android.material.R.attr.scrimBackground);

        assertNotEquals(0, onSecondary);
        assertNotEquals(0, tertiaryContainer);
        assertNotEquals(0, onTertiaryContainer);
        assertNotEquals(0, inverseSurface);
        assertNotEquals(0, inverseOnSurface);
        assertNotEquals(0, inversePrimary);
        assertNotEquals(0, surfaceDim);
        assertNotEquals(0, surfaceBright);
        assertNotEquals(0, scrim);
        assertNotEquals(primary, secondary);
        assertNotEquals(primary, tertiary);

        TypedValue dialogTheme = new TypedValue();
        assertTrue(
                activity.getTheme()
                        .resolveAttribute(
                                com.google.android.material.R.attr.materialAlertDialogTheme,
                                dialogTheme,
                                true));
        Context dialogContext = new ContextThemeWrapper(activity, dialogTheme.resourceId);
        assertNotEquals(
                resolveAttrColor(activity, com.google.android.material.R.attr.colorSurface),
                resolveAttrColor(
                        dialogContext,
                        com.google.android.material.R.attr.colorSurfaceContainerHigh));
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
            ViewGroup content = activity.findViewById(R.id.help_content);
            assertNotNull(toggle);
            assertNotNull(content);
            assertEquals(View.GONE, content.getVisibility());

            toggle.performClick();
            assertEquals(View.VISIBLE, content.getVisibility());
            assertTrue(content.getChildCount() > 0);
            assertTrue(content.getChildAt(0) instanceof MaterialCardView);

            toggle.performClick();
            assertEquals(View.GONE, content.getVisibility());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    @Config(sdk = 35)
    public void dynamicColorDefaultsOffAndTogglesCleanly() {
        assertFalse(Settings.isDynamicColor(app));
        for (Settings.Theme theme : new Settings.Theme[] {Settings.Theme.LIGHT, Settings.Theme.DARK}) {
            Settings.setTheme(app, theme);
            Settings.setDynamicColor(app, false);
            var controller = Robolectric.buildActivity(MainActivity.class).setup();
            try {
                MainActivity activity = controller.get();
                MaterialSwitch dynamicSwitch = activity.findViewById(R.id.dynamic_color_switch);
                assertNotNull(dynamicSwitch);
                assertFalse(dynamicSwitch.isChecked());
                dynamicSwitch.performClick();
                assertTrue(Settings.isDynamicColor(app));
                shadowOf(Looper.getMainLooper()).idle();
                MaterialSwitch recreated =
                        controller.get().findViewById(R.id.dynamic_color_switch);
                assertNotNull(recreated);
                assertTrue(recreated.isChecked());
            } finally {
                controller.pause().stop().destroy();
            }
        }
    }

    @Test
    @Config(sdk = 35)
    public void buttonHierarchyTouchTargetsAndAboutTopAppBarFollowMaterial3() {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = controller.get();
            MaterialButton about = activity.findViewById(R.id.about_button);
            assertNotNull(about);
            assertTrue(about.getStrokeWidth() > 0);

            MaterialButtonToggleGroup themeGroup = activity.findViewById(R.id.theme_group);
            assertNotNull(themeGroup);
            int minTouchPx = Ui.dp(activity, 48);
            for (int i = 0; i < themeGroup.getChildCount(); i++) {
                View child = themeGroup.getChildAt(i);
                assertTrue(child.getMinimumHeight() >= minTouchPx);
            }

            LinearLayout probe = new LinearLayout(activity);
            Ui.Callout titleOnly =
                    Ui.callout(
                            activity,
                            probe,
                            View.NO_ID,
                            R.drawable.ic_check,
                            "Ready",
                            null,
                            Ui.Tone.ACCENT);
            assertEquals(View.VISIBLE, titleOnly.title.getVisibility());
            assertEquals(View.GONE, titleOnly.body.getVisibility());
        } finally {
            controller.pause().stop().destroy();
        }

        var aboutController = Robolectric.buildActivity(AboutActivity.class).setup();
        try {
            AboutActivity about = aboutController.get();
            MaterialToolbar toolbar = about.findViewById(R.id.top_app_bar);
            assertNotNull(toolbar);
            ImageButton navButton = null;
            for (int i = 0; i < toolbar.getChildCount(); i++) {
                if (toolbar.getChildAt(i) instanceof ImageButton) {
                    navButton = (ImageButton) toolbar.getChildAt(i);
                    break;
                }
            }
            assertNotNull(navButton);
            navButton.performClick();
            assertTrue(about.isFinishing());
        } finally {
            aboutController.pause().stop().destroy();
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
