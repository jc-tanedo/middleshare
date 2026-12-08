package dev.middleshare;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class FacebookRedirectResolverTest {
    @Test
    public void resolvesShareRedirectChainToCanonicalReelUrl() {
        List<String> fetched = new ArrayList<>();
        FacebookRedirectResolver resolver =
                new FacebookRedirectResolver(
                        url -> {
                            fetched.add(url);
                            if (url.contains("/share/r/token1")) {
                                return FacebookRedirectResolver.Response.redirect(
                                        302, "https://m.facebook.com/share/r/token2/?mibextid=x");
                            }
                            if (url.contains("/share/r/token2")) {
                                return FacebookRedirectResolver.Response.redirect(
                                        302, "https://www.facebook.com/reel/917525744/?rdid=abc");
                            }
                            throw new AssertionError("Unexpected extra fetch: " + url);
                        });

        String resolved =
                resolver.resolve("https://m.facebook.com/share/r/token1/?mibextid=foo");
        assertEquals("https://www.facebook.com/reel/917525744/", resolved);
        assertEquals(2, fetched.size());
    }

    @Test
    public void extractsCanonicalOgUrlWhenPageReturns200Html() {
        FacebookRedirectResolver resolver =
                new FacebookRedirectResolver(
                        url ->
                                FacebookRedirectResolver.Response.ok(
                                        "<html><head>"
                                                + "<meta property=\"og:url\" content=\"https://www.facebook.com/reel/444555666/?ref=share\">"
                                                + "</head></html>"));

        assertEquals(
                "https://www.facebook.com/reel/444555666/",
                resolver.resolve("https://fb.watch/shortCode/"));
    }

    @Test
    public void blocksCrossHostSsrfRedirectsAndLoginGatesAndFallsBackSafely() {
        FacebookRedirectResolver external =
                new FacebookRedirectResolver(
                        url ->
                                FacebookRedirectResolver.Response.redirect(
                                        302, "http://127.0.0.1:8080/internal"));
        assertEquals(
                "https://www.facebook.com/share/r/tok/",
                external.resolve("https://m.facebook.com/share/r/tok/?rdid=1"));

        FacebookRedirectResolver loginGate =
                new FacebookRedirectResolver(
                        url ->
                                FacebookRedirectResolver.Response.redirect(
                                        302, "https://www.facebook.com/login/?next=..."));
        assertEquals(
                "https://www.facebook.com/share/r/tok/",
                loginGate.resolve("https://www.facebook.com/share/r/tok/"));
    }

    @Test
    public void capsRedirectHopsAndHandlesNetworkErrorsGracefully() {
        int[] calls = {0};
        FacebookRedirectResolver loop =
                new FacebookRedirectResolver(
                        url -> {
                            calls[0]++;
                            return FacebookRedirectResolver.Response.redirect(
                                    302, "https://www.facebook.com/share/r/hop" + calls[0]);
                        });
        assertEquals(
                "https://www.facebook.com/share/r/hop0",
                loop.resolve("https://www.facebook.com/share/r/hop0"));
        assertEquals(5, calls[0]);

        FacebookRedirectResolver failing =
                new FacebookRedirectResolver(
                        url -> {
                            throw new IOException("timeout");
                        });
        assertEquals(
                "https://fb.watch/abc/",
                failing.resolve("https://fb.watch/abc/?mibextid=1"));
    }

    @Test
    public void skipsNetworkForNonFacebookOrAlreadyCanonicalUrls() {
        FacebookRedirectResolver resolver =
                new FacebookRedirectResolver(
                        url -> {
                            throw new AssertionError("Should not fetch " + url);
                        });
        assertEquals(
                "https://www.facebook.com/reel/12345/",
                resolver.resolve("https://m.facebook.com/reel/12345/?rdid=x"));
        assertEquals("https://youtu.be/abc", resolver.resolve("https://youtu.be/abc"));
    }
}
