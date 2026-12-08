package dev.middleshare;

import static org.junit.Assert.*;

import org.junit.Test;

public class FacebookUrlsTest {
    @Test
    public void unwrapsLinkShimAndStripsTrackingParams() {
        String shimmed =
                "https://l.facebook.com/l.php?u=https%3A%2F%2Fm.facebook.com%2Freel%2F123456%2F%3Fmibextid%3Dabc%26rdid%3Dxyz&h=AT0";
        assertEquals("https://www.facebook.com/reel/123456/", FacebookUrls.canonicalize(shimmed));

        String outbound =
                "https://lm.facebook.com/l.php?u=https%3A%2F%2Fyoutu.be%2FdQw4w9WgXcQ%3Fsi%3D1&h=AT1";
        assertEquals("https://youtu.be/dQw4w9WgXcQ?si=1", FacebookUrls.canonicalize(outbound));
    }

    @Test
    public void ignoresUnsafeLinkShimTargets() {
        String fileShim = "https://l.facebook.com/l.php?u=file%3A%2F%2F%2Fetc%2Fpasswd";
        assertEquals(fileShim, FacebookUrls.canonicalize(fileShim));

        String userInfoShim = "https://l.facebook.com/l.php?u=https%3A%2F%2Fuser%3Apass%40example.com%2Fv";
        assertEquals(userInfoShim, FacebookUrls.canonicalize(userInfoShim));
    }

    @Test
    public void normalizesMobileSubdomainsReelsPathAndPreservesWatchParams() {
        assertEquals(
                "https://www.facebook.com/reel/987654321/",
                FacebookUrls.canonicalize(
                        "https://m.facebook.com/reels/987654321/?mibextid=wwXIfr&sfnsn=mo"));
        assertEquals(
                "https://www.facebook.com/watch/?v=555123",
                FacebookUrls.canonicalize(
                        "https://web.facebook.com/watch/?v=555123&ref=sharing&rdid=abc"));
        assertEquals(
                "https://fb.watch/abcDEF12/",
                FacebookUrls.canonicalize("https://fb.watch/abcDEF12/?mibextid=123"));
    }

    @Test
    public void unifiesAllFacebookHostsInSettingsVideoHost() {
        for (String url :
                new String[] {
                    "https://facebook.com/reel/123",
                    "https://www.facebook.com/reel/123",
                    "https://m.facebook.com/share/r/token/",
                    "https://web.facebook.com/watch/?v=123",
                    "https://mbasic.facebook.com/story.php?story_fbid=1&id=2",
                    "https://fb.watch/xyz/",
                    "https://l.facebook.com/l.php?u=https%3A%2F%2Fwww.facebook.com%2Freel%2F123"
                }) {
            assertEquals("Expected unified host for " + url, "facebook.com", Settings.videoHost(url));
        }
        assertEquals(
                "youtu.be",
                Settings.videoHost(
                        "https://l.facebook.com/l.php?u=https%3A%2F%2Fyoutu.be%2Fabc"));
    }

    @Test
    public void detectsShareAndWatchShortUrlsNeedingRedirectResolution() {
        assertTrue(FacebookUrls.needsRedirectResolution("https://www.facebook.com/share/r/17c4N6YdDc/"));
        assertTrue(FacebookUrls.needsRedirectResolution("https://m.facebook.com/share/v/abc123/"));
        assertTrue(FacebookUrls.needsRedirectResolution("https://www.facebook.com/share/abc123/"));
        assertTrue(FacebookUrls.needsRedirectResolution("https://fb.watch/abc123/"));

        assertFalse(FacebookUrls.needsRedirectResolution("https://www.facebook.com/reel/123456/"));
        assertFalse(FacebookUrls.needsRedirectResolution("https://www.facebook.com/watch/?v=123456"));
        assertFalse(FacebookUrls.needsRedirectResolution("https://youtu.be/abc"));
    }
}
