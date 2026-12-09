package dev.middleshare;

import static org.junit.Assert.*;

import org.junit.Test;

public class LinkCleanerTest {
    @Test
    public void stripsGlobalTrackingParamsCaseInsensitivelyAndRemovesEmptyQuery() {
        assertEquals(
                "https://example.com/post#details",
                LinkCleaner.clean(
                        "https://example.com/post?UTM_SOURCE=news&mtm_campaign=a&pk_kwd=b"
                                + "&mc_cid=c&oly_enc_id=d&hsa_acc=e&ga_source=f&_hsenc=g"
                                + "&icid=h&fbclid=i&gclid=j&gbraid=k&wbraid=l&dclid=m"
                                + "&msclkid=n&yclid=o&twclid=p&ttclid=q&li_fat_id=r"
                                + "&igshid=s&igsh=t&si=u&mibextid=v&rdid=w&sfnsn=x"
                                + "&wtsid=y&eav=z&paipv=1&feature=share&pp=2&ref_src=twsrc"
                                + "&ref_url=https%3A%2F%2Fx.com&is_from_webapp=1"
                                + "&sender_device=pc&sender_web_id=123&share_app_id=456"
                                + "&share_item_id=789&share_link_id=abc&social_sharing=1"
                                + "&tt_from=copy&spm=1.2&scm=3.4&scid=5&vero_id=6"
                                + "&vero_conv=7&mkt_tok=8&nr_email_referer=9&zanpid=10"
                                + "&_openstat=11&hsctatracking=12#details"));

        assertTrue(
                LinkCleaner.hasTrackingParams("https://example.com/post?utm_medium=social"));
        assertFalse(LinkCleaner.hasTrackingParams("https://example.com/post?id=42"));
        assertFalse(LinkCleaner.hasTrackingParams("https://example.com/post"));
    }

    @Test
    public void preservesFunctionalYouTubeAndFacebookParamsWhileStrippingNoise() {
        assertEquals(
                "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s&list=PL123&index=3#t=42",
                LinkCleaner.clean(
                        "https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=track&t=42s"
                                + "&list=PL123&index=3&feature=youtu.be&pp=ygU#t=42"));

        assertEquals(
                "https://youtu.be/dQw4w9WgXcQ?t=90",
                LinkCleaner.clean("https://youtu.be/dQw4w9WgXcQ?si=share123&t=90"));

        assertEquals(
                "https://www.facebook.com/watch/?v=12345&story_fbid=67&id=89",
                LinkCleaner.clean(
                        "https://www.facebook.com/watch/?v=12345&story_fbid=67&id=89"
                                + "&mibextid=wwXIfr&__cft__%5B0%5D=abc&__tn__=R&ref=share"
                                + "&refid=52&fs=e&share_url=https%3A%2F%2Ffb.watch%2Fx"));

        assertEquals(
                "https://fb.watch/abc123/",
                LinkCleaner.clean("https://fb.watch/abc123/?ref=embed&mibextid=1"));
    }

    @Test
    public void stripsHostScopedParamsForTwitterRedditSpotifyAndAmazon() {
        assertEquals(
                "https://x.com/user/status/123456",
                LinkCleaner.clean(
                        "https://x.com/user/status/123456?s=20&t=abcdef&cxt=HHwW&cn=Zmx"));
        assertEquals(
                "https://mobile.twitter.com/user/status/123456",
                LinkCleaner.clean("https://mobile.twitter.com/user/status/123456?s=46&t=xyz"));
        assertEquals(
                "https://www.reddit.com/r/androiddev/comments/abc/title/?sort=top",
                LinkCleaner.clean(
                        "https://www.reddit.com/r/androiddev/comments/abc/title/?share_id=1"
                                + "&rdt=2&correlation_id=3&ref_campaign=4&ref_source=5&sort=top"));
        assertEquals(
                "https://open.spotify.com/track/123",
                LinkCleaner.clean("https://open.spotify.com/track/123?si=abc&nd=1&dlsi=xyz"));
        assertEquals(
                "https://www.amazon.co.uk/dp/B000123?th=1",
                LinkCleaner.clean(
                        "https://www.amazon.co.uk/dp/B000123?th=1&pd_rd_w=a&pf_rd_p=b"
                                + "&qid=1&sr=8-1&sprefix=c&crid=d&dib=e&dib_tag=se"
                                + "&tag=aff-20&linkCode=ll1&linkId=xyz"));
    }

    @Test
    public void preservesPercentEncodingOrderFragmentsAndMalformedOrNonHttpInputs() {
        String encoded = "https://example.com/search?q=hello%20world+foo&lang=en#top";
        assertEquals(encoded, LinkCleaner.clean(encoded));
        assertFalse(LinkCleaner.hasTrackingParams(encoded));

        assertEquals(
                "https://example.com/a?keep%20key=val%2F1&b=2",
                LinkCleaner.clean("https://example.com/a?keep%20key=val%2F1&utm_source=x&b=2"));

        assertNull(LinkCleaner.clean(null));
        assertEquals("", LinkCleaner.clean(""));
        assertEquals("not a url", LinkCleaner.clean("not a url"));
        assertEquals("ftp://example.com/file?utm_source=x", LinkCleaner.clean("ftp://example.com/file?utm_source=x"));
    }
}
