package dev.middleshare;

import java.io.UnsupportedEncodingException;
import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Strips known tracking query parameters from HTTP/HTTPS URLs while preserving functional ones.
 */
final class LinkCleaner {
    private static final String[] GLOBAL_PREFIXES = {
        "utm_", "mtm_", "pk_", "mc_", "oly_", "hsa_", "ga_", "_hs", "icid"
    };

    private static final Set<String> GLOBAL_PARAMS =
            Set.of(
                    "fbclid",
                    "gclid",
                    "gbraid",
                    "wbraid",
                    "dclid",
                    "msclkid",
                    "yclid",
                    "twclid",
                    "ttclid",
                    "li_fat_id",
                    "igshid",
                    "igsh",
                    "si",
                    "mibextid",
                    "rdid",
                    "sfnsn",
                    "wtsid",
                    "eav",
                    "paipv",
                    "feature",
                    "pp",
                    "ref_src",
                    "ref_url",
                    "is_from_webapp",
                    "sender_device",
                    "sender_web_id",
                    "share_app_id",
                    "share_item_id",
                    "share_link_id",
                    "social_sharing",
                    "tt_from",
                    "spm",
                    "scm",
                    "scid",
                    "vero_id",
                    "vero_conv",
                    "mkt_tok",
                    "nr_email_referer",
                    "zanpid",
                    "_openstat",
                    "hsctatracking");

    private static final Set<String> TWITTER_PARAMS = Set.of("s", "t", "cxt", "cn");
    private static final Set<String> FACEBOOK_PARAMS =
            Set.of("ref", "refid", "fs", "share_url", "__tn__");
    private static final Set<String> REDDIT_PARAMS =
            Set.of("share_id", "rdt", "correlation_id", "ref_campaign", "ref_source");
    private static final Set<String> SPOTIFY_PARAMS = Set.of("nd", "dlsi");
    private static final Set<String> AMAZON_PARAMS =
            Set.of("qid", "sr", "sprefix", "crid", "dib", "dib_tag", "tag", "linkcode", "linkid");

    private LinkCleaner() {}

    static boolean hasTrackingParams(String rawUrl) {
        if (rawUrl == null) return false;
        return !clean(rawUrl).equals(rawUrl);
    }

    static String clean(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) return rawUrl;
        URI uri;
        try {
            uri = new URI(rawUrl);
        } catch (URISyntaxException | IllegalArgumentException ignored) {
            return rawUrl;
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null
                || host == null
                || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            return rawUrl;
        }
        String rawQuery = uri.getRawQuery();
        if (rawQuery == null || rawQuery.isEmpty()) return rawUrl;

        String asciiHost = toAsciiLower(host);
        String[] pairs = rawQuery.split("&", -1);
        List<String> kept = new ArrayList<>(pairs.length);
        boolean strippedAny = false;
        for (String pair : pairs) {
            if (pair.isEmpty()) {
                strippedAny = true;
                continue;
            }
            int eq = pair.indexOf('=');
            String rawKey = eq >= 0 ? pair.substring(0, eq) : pair;
            String key = normalizeKey(rawKey);
            if (shouldStrip(asciiHost, key)) {
                strippedAny = true;
            } else {
                kept.add(pair);
            }
        }
        if (!strippedAny) return rawUrl;

        StringBuilder rebuilt = new StringBuilder();
        rebuilt.append(scheme).append("://").append(uri.getRawAuthority());
        if (uri.getRawPath() != null) rebuilt.append(uri.getRawPath());
        if (!kept.isEmpty()) rebuilt.append('?').append(String.join("&", kept));
        if (uri.getRawFragment() != null) rebuilt.append('#').append(uri.getRawFragment());
        return rebuilt.toString();
    }

    private static String normalizeKey(String rawKey) {
        String decoded;
        try {
            decoded = URLDecoder.decode(rawKey, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new AssertionError(e);
        } catch (IllegalArgumentException ignored) {
            decoded = rawKey;
        }
        return decoded.toLowerCase(Locale.ROOT);
    }

    private static boolean shouldStrip(String host, String key) {
        for (String prefix : GLOBAL_PREFIXES) {
            if (key.startsWith(prefix)) return true;
        }
        if (GLOBAL_PARAMS.contains(key)) return true;
        if (matchesDomain(host, "x.com") || matchesDomain(host, "twitter.com")) {
            return TWITTER_PARAMS.contains(key);
        }
        if (matchesDomain(host, "facebook.com") || matchesDomain(host, "fb.watch")) {
            return key.startsWith("__cft__") || FACEBOOK_PARAMS.contains(key);
        }
        if (matchesDomain(host, "reddit.com")) {
            return REDDIT_PARAMS.contains(key);
        }
        if (matchesDomain(host, "spotify.com")) {
            return SPOTIFY_PARAMS.contains(key);
        }
        if (isAmazonHost(host)) {
            return key.startsWith("pd_rd_")
                    || key.startsWith("pf_rd_")
                    || AMAZON_PARAMS.contains(key);
        }
        return false;
    }

    private static boolean matchesDomain(String host, String domain) {
        return domain.equals(host) || host.endsWith("." + domain);
    }

    private static boolean isAmazonHost(String host) {
        return host.startsWith("amazon.") || host.contains(".amazon.");
    }

    private static String toAsciiLower(String host) {
        try {
            return IDN.toASCII(host).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException ignored) {
            return host.toLowerCase(Locale.ROOT);
        }
    }
}
