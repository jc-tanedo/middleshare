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
import java.util.regex.Pattern;

/** Normalizes Facebook share/mobile URLs and unifies Facebook hosts without touching cookies. */
final class FacebookUrls {
    private static final Set<String> TRACKING_PARAMS =
            Set.of(
                    "mibextid",
                    "rdid",
                    "sfnsn",
                    "ref",
                    "fs",
                    "s",
                    "share_url",
                    "eav",
                    "paipv",
                    "comment_tracking",
                    "app",
                    "fbclid",
                    "__cft__",
                    "__tn__",
                    "notif_t",
                    "notif_id",
                    "refsrc",
                    "refid",
                    "hc_ref",
                    "fref",
                    "pnref");

    private static final Set<String> NORMALIZED_WEB_HOSTS =
            Set.of(
                    "facebook.com",
                    "m.facebook.com",
                    "mbasic.facebook.com",
                    "web.facebook.com",
                    "touch.facebook.com",
                    "x.facebook.com",
                    "h.facebook.com",
                    "free.facebook.com",
                    "mtouch.facebook.com");

    private static final Pattern REELS_PLURAL_PATH =
            Pattern.compile("^/reels/([0-9]+)(?:/.*)?$");
    private static final Pattern SHARE_PATH =
            Pattern.compile("^/share/(?:(?:r|v|p)/[^/]+|[A-Za-z0-9_-]+)/?$");

    private FacebookUrls() {}

    static boolean isAllowedFacebookHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String ascii = toAsciiLower(host);
        return "facebook.com".equals(ascii)
                || ascii.endsWith(".facebook.com")
                || "fb.watch".equals(ascii)
                || ascii.endsWith(".fb.watch");
    }

    static boolean isFacebookUrl(String rawUrl) {
        URI uri = parseHttpUri(rawUrl);
        return uri != null && isAllowedFacebookHost(uri.getHost());
    }

    static String canonicalize(String rawUrl) {
        URI uri = parseHttpUri(rawUrl);
        if (uri == null) return rawUrl;
        String host = toAsciiLower(uri.getHost());
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        if (("l.facebook.com".equals(host) || "lm.facebook.com".equals(host))
                && "/l.php".equals(path)) {
            String target = queryParam(uri.getRawQuery(), "u");
            URI unwrapped = parseHttpUri(target);
            if (unwrapped == null) return rawUrl;
            uri = unwrapped;
            host = toAsciiLower(uri.getHost());
            path = uri.getRawPath() == null ? "" : uri.getRawPath();
        }
        if (!isAllowedFacebookHost(host)) {
            return uri.toASCIIString();
        }
        String nextHost = NORMALIZED_WEB_HOSTS.contains(host) ? "www.facebook.com" : host;
        String nextPath = path;
        var reelsMatch = REELS_PLURAL_PATH.matcher(nextPath);
        if (reelsMatch.matches()) {
            nextPath = "/reel/" + reelsMatch.group(1) + "/";
        }
        String filteredQuery = stripTrackingQuery(uri.getRawQuery());
        try {
            StringBuilder rebuilt = new StringBuilder();
            rebuilt.append(uri.getScheme().toLowerCase(Locale.ROOT)).append("://").append(nextHost);
            if (uri.getPort() != -1) rebuilt.append(':').append(uri.getPort());
            rebuilt.append(nextPath);
            if (filteredQuery != null) rebuilt.append('?').append(filteredQuery);
            if (uri.getRawFragment() != null) rebuilt.append('#').append(uri.getRawFragment());
            return new URI(rebuilt.toString()).toASCIIString();
        } catch (URISyntaxException ignored) {
            return rawUrl;
        }
    }

    static String normalizedHost(String rawUrl) {
        if (rawUrl == null) return null;
        String canonical = canonicalize(rawUrl);
        URI uri = parseHttpUri(canonical);
        if (uri == null) {
            try {
                String fallback = URI.create(canonical).getHost();
                if (fallback == null) return null;
                return normalizeHostValue(fallback);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return normalizeHostValue(uri.getHost());
    }

    static boolean needsRedirectResolution(String rawUrl) {
        URI uri = parseHttpUri(canonicalize(rawUrl));
        if (uri == null) return false;
        String host = toAsciiLower(uri.getHost());
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        if ("fb.watch".equals(host) || host.endsWith(".fb.watch")) {
            return path.length() > 1;
        }
        return isAllowedFacebookHost(host) && SHARE_PATH.matcher(path).matches();
    }

    private static String normalizeHostValue(String host) {
        String ascii = toAsciiLower(host);
        if (isAllowedFacebookHost(ascii)) return "facebook.com";
        if (ascii.startsWith("www.")) ascii = ascii.substring(4);
        return ascii;
    }

    private static String toAsciiLower(String host) {
        try {
            return IDN.toASCII(host).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException ignored) {
            return host.toLowerCase(Locale.ROOT);
        }
    }

    private static URI parseHttpUri(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) return null;
        try {
            URI uri = new URI(rawUrl);
            String scheme = uri.getScheme();
            if (scheme == null
                    || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                    || uri.getHost() == null
                    || uri.getRawUserInfo() != null) {
                return null;
            }
            return uri;
        } catch (URISyntaxException | IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String decodeUtf8(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new AssertionError(e);
        } catch (IllegalArgumentException ignored) {
            return value;
        }
    }

    private static String queryParam(String rawQuery, String targetName) {
        if (rawQuery == null || rawQuery.isEmpty()) return null;
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            String rawKey = eq >= 0 ? pair.substring(0, eq) : pair;
            String key = decodeUtf8(rawKey);
            if (targetName.equals(key) && eq >= 0) {
                return decodeUtf8(pair.substring(eq + 1));
            }
        }
        return null;
    }

    private static String stripTrackingQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isEmpty()) return null;
        List<String> kept = new ArrayList<>();
        for (String pair : rawQuery.split("&")) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            String rawKey = eq >= 0 ? pair.substring(0, eq) : pair;
            String decodedKey = decodeUtf8(rawKey);
            int bracket = decodedKey.indexOf('[');
            String baseKey =
                    (bracket >= 0 ? decodedKey.substring(0, bracket) : decodedKey)
                            .toLowerCase(Locale.ROOT);
            if (!TRACKING_PARAMS.contains(baseKey)) {
                kept.add(pair);
            }
        }
        return kept.isEmpty() ? null : String.join("&", kept);
    }
}
