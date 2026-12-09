package dev.middleshare;

import static org.junit.Assert.*;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SettingsTest {
    private Context context;

    @Before
    public void setup() {
        context = RuntimeEnvironment.getApplication();
    }

    @Test
    public void saveSiteQualityNormalizesBareDomainsUnifiesFacebookAndRenames() {
        String saved =
                Settings.saveSiteQuality(
                        context, null, "https://WWW.Example.com/video", VideoQuality.MOBILE);
        assertEquals("example.com", saved);
        assertEquals(VideoQuality.MOBILE, Settings.getVideoQuality(context, "example.com"));

        String fb =
                Settings.saveSiteQuality(
                        context, null, "m.facebook.com", VideoQuality.STANDARD);
        assertEquals("facebook.com", fb);
        assertEquals(
                VideoQuality.STANDARD,
                Settings.getVideoQuality(
                        context, Settings.videoHost("https://fb.watch/abc123/")));

        String renamed =
                Settings.saveSiteQuality(context, "example.com", "example.net", VideoQuality.FULL);
        assertEquals("example.net", renamed);
        assertEquals(
                List.of("example.net", "facebook.com"), Settings.videoQualityHosts(context));
        assertEquals(VideoQuality.BEST, Settings.getVideoQuality(context, "example.com"));
        assertEquals(VideoQuality.FULL, Settings.getVideoQuality(context, "example.net"));
    }

    @Test
    public void saveSiteQualityRejectsInvalidHostsAndCustomOverride() {
        assertThrows(
                IllegalArgumentException.class,
                () -> Settings.saveSiteQuality(context, null, "   ", VideoQuality.MOBILE));
        assertThrows(
                IllegalArgumentException.class,
                () -> Settings.saveSiteQuality(context, null, "not a host", VideoQuality.MOBILE));
        assertThrows(
                IllegalArgumentException.class,
                () -> Settings.saveSiteQuality(context, null, "example.com", VideoQuality.CUSTOM));
    }

    @Test
    public void unifiedNotificationPromptedFlagPersistsAndCanBeCleared() {
        assertFalse(Settings.wasNotificationPrompted(context));
        Settings.markNotificationPrompted(context);
        assertTrue(Settings.wasNotificationPrompted(context));
        Settings.clearNotificationPrompted(context);
        assertFalse(Settings.wasNotificationPrompted(context));

        // Legacy video-notifications preference is honored smoothly.
        context.getSharedPreferences("video-notifications", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("prompted", true)
                .commit();
        assertTrue(Settings.wasNotificationPrompted(context));
    }

    @Test
    public void imageQualityAndMetadataStripPreferencesPersistWithSafeDefaults() {
        assertEquals(Settings.ImageQuality.HIGH, Settings.getImageQuality(context));
        assertEquals(92, Settings.ImageQuality.HIGH.jpegQuality);
        assertEquals(0, Settings.ImageQuality.HIGH.maxDimension);

        Settings.setImageQuality(context, Settings.ImageQuality.BALANCED);
        assertEquals(Settings.ImageQuality.BALANCED, Settings.getImageQuality(context));
        assertEquals(82, Settings.ImageQuality.BALANCED.jpegQuality);
        assertEquals(2048, Settings.ImageQuality.BALANCED.maxDimension);

        Settings.setImageQuality(context, Settings.ImageQuality.COMPACT);
        assertEquals(Settings.ImageQuality.COMPACT, Settings.getImageQuality(context));
        assertEquals(72, Settings.ImageQuality.COMPACT.jpegQuality);
        assertEquals(1280, Settings.ImageQuality.COMPACT.maxDimension);

        context.getSharedPreferences("conversion", Context.MODE_PRIVATE)
                .edit()
                .putString("image_quality", "UNKNOWN")
                .commit();
        assertEquals(Settings.ImageQuality.HIGH, Settings.getImageQuality(context));

        assertFalse(Settings.isStripMetadata(context));
        Settings.setStripMetadata(context, true);
        assertTrue(Settings.isStripMetadata(context));
        Settings.setStripMetadata(context, false);
        assertFalse(Settings.isStripMetadata(context));
    }
}
