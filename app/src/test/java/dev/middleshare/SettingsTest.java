package dev.middleshare;

import static org.junit.Assert.*;

import android.content.ComponentName;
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

    @Test
    public void cleanLinkOnlyRulesNormalizePersistRenameAndReplaceQuality() {
        Settings.saveSiteQuality(context, null, "amazon.com", VideoQuality.MOBILE);
        assertFalse(Settings.isCleanLinkOnly(context, "amazon.com"));

        String saved =
                Settings.saveSiteCleanLinkOnly(
                        context, null, "https://WWW.Amazon.com/dp/B001");
        assertEquals("amazon.com", saved);
        assertTrue(Settings.isCleanLinkOnly(context, "amazon.com"));
        assertTrue(Settings.videoQualityHosts(context).contains("amazon.com"));

        // Switching back to a preset quality clears clean-link-only.
        Settings.saveSiteQuality(context, "amazon.com", "m.facebook.com", VideoQuality.STANDARD);
        assertFalse(Settings.isCleanLinkOnly(context, "amazon.com"));
        assertFalse(Settings.isCleanLinkOnly(context, "facebook.com"));
        assertEquals(VideoQuality.STANDARD, Settings.getVideoQuality(context, "facebook.com"));

        // Switching to clean-link-only via rename replaces quality on new host and clears old host.
        String renamed = Settings.saveSiteCleanLinkOnly(context, "facebook.com", "x.com");
        assertEquals("x.com", renamed);
        assertFalse(Settings.videoQualityHosts(context).contains("facebook.com"));
        assertTrue(Settings.isCleanLinkOnly(context, "x.com"));

        Settings.clearVideoQuality(context, "x.com");
        assertFalse(Settings.isCleanLinkOnly(context, "x.com"));
        assertFalse(Settings.videoQualityHosts(context).contains("x.com"));
    }

    @Test
    public void multiFavoriteListCapsDeduplicatesFallsBackAndResolvesShortcutsSafely() {
        Settings.setFavorite(context, null);
        assertTrue(Settings.getFavorites(context).isEmpty());
        assertNull(Settings.resolveFavoriteShortcut(context, "anything"));

        // Legacy single "favorite_app" preference still resolves cleanly.
        ComponentName legacy = new ComponentName("org.legacy", "org.legacy.Share");
        context.getSharedPreferences("conversion", Context.MODE_PRIVATE)
                .edit()
                .putString("favorite_app", legacy.flattenToString())
                .commit();
        assertEquals(legacy, Settings.getFavorite(context));
        assertEquals(List.of(legacy), Settings.getFavorites(context));

        ComponentName fav1 = new ComponentName("org.one", "org.one.Send");
        ComponentName fav2 = new ComponentName("org.two", "org.two.Send");
        ComponentName fav3 = new ComponentName("org.three", "org.three.Send");
        ComponentName fav4 = new ComponentName("org.four", "org.four.Send");
        ComponentName fav5 = new ComponentName("org.five", "org.five.Send");

        Settings.setFavorite(context, fav1);
        Settings.addFavorite(context, fav2);
        Settings.addFavorite(context, fav2);
        Settings.addFavorite(context, fav3);
        Settings.addFavorite(context, fav4);
        Settings.addFavorite(context, fav5);

        List<ComponentName> list = Settings.getFavorites(context);
        assertEquals(Settings.MAX_FAVORITES, list.size());
        assertEquals(List.of(fav1, fav2, fav3, fav4), list);
        assertEquals(fav1, Settings.getFavorite(context));

        assertEquals(
                fav2,
                Settings.resolveFavoriteShortcut(
                        context, FavoriteShortcuts.shortcutIdFor(fav2)));
        // Unknown or forged shortcut IDs fall back to primary saved favorite, never unsaved target.
        assertEquals(fav1, Settings.resolveFavoriteShortcut(context, "malicious.app/malicious.Send"));
        assertEquals(
                fav1,
                Settings.resolveFavoriteShortcut(
                        context, FavoriteShortcuts.shortcutIdFor(fav5)));

        Settings.removeFavorite(context, fav1);
        assertEquals(fav2, Settings.getFavorite(context));
        assertEquals(List.of(fav2, fav3, fav4), Settings.getFavorites(context));
    }

    @Test
    public void preserveAnimatedWebpDefaultsTrueAndPersistsToggle() {
        assertTrue(Settings.isPreserveAnimatedWebp(context));
        Settings.setPreserveAnimatedWebp(context, false);
        assertFalse(Settings.isPreserveAnimatedWebp(context));
        Settings.setPreserveAnimatedWebp(context, true);
        assertTrue(Settings.isPreserveAnimatedWebp(context));
    }
}
