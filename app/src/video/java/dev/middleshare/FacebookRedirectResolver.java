package dev.middleshare;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cookie-free, host-allowlisted redirect resolver for opaque Facebook share/watch URLs.
 */
final class FacebookRedirectResolver implements VideoExtractor.RedirectResolver {
    static final int MAX_HOPS = 5;
    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 5_000;
    private static final int MAX_HTML_BYTES = 256 * 1024;

    private static final Pattern OG_URL_FORWARD =
            Pattern.compile(
                    "<meta\\b[^>]*\\bproperty\\s*=\\s*[\"']og:url[\"'][^>]*\\bcontent\\s*=\\s*[\"']([^\"']+)[\"']",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern OG_URL_REVERSED =
            Pattern.compile(
                    "<meta\\b[^>]*\\bcontent\\s*=\\s*[\"']([^\"']+)[\"'][^>]*\\bproperty\\s*=\\s*[\"']og:url[\"']",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern LINK_CANONICAL_FORWARD =
            Pattern.compile(
                    "<link\\b[^>]*\\brel\\s*=\\s*[\"']canonical[\"'][^>]*\\bhref\\s*=\\s*[\"']([^\"']+)[\"']",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern LINK_CANONICAL_REVERSED =
            Pattern.compile(
                    "<link\\b[^>]*\\bhref\\s*=\\s*[\"']([^\"']+)[\"'][^>]*\\brel\\s*=\\s*[\"']canonical[\"']",
                    Pattern.CASE_INSENSITIVE);

    private static final Pattern CANONICAL_VIDEO_PATH =
            Pattern.compile("^/(?:reel/\\d+|watch/?|[^/]+/videos/[^/]+).*");

    interface Transport {
        Response fetch(String url) throws IOException;
    }

    static final class Response {
        final int statusCode;
        final String location;
        final String body;

        private Response(int statusCode, String location, String body) {
            this.statusCode = statusCode;
            this.location = location;
            this.body = body;
        }

        static Response redirect(int statusCode, String location) {
            return new Response(statusCode, location, null);
        }

        static Response ok(String body) {
            return new Response(200, null, body);
        }
    }

    private final Transport transport;

    FacebookRedirectResolver() {
        this(new HttpTransport());
    }

    FacebookRedirectResolver(Transport transport) {
        this.transport = transport;
    }

    @Override
    public String resolve(String rawUrl) {
        String clean = FacebookUrls.canonicalize(rawUrl);
        if (!FacebookUrls.needsRedirectResolution(clean)) return clean;

        String current = clean;
        for (int hop = 0; hop < MAX_HOPS; hop++) {
            Response response;
            try {
                response = transport.fetch(current);
            } catch (IOException | RuntimeException ignored) {
                return clean;
            }
            if (response == null) return clean;
            if (response.statusCode >= 300 && response.statusCode < 400 && response.location != null) {
                String next = resolveSafeTarget(current, response.location);
                if (next == null || isAuthGate(next)) return clean;
                String canonicalNext = FacebookUrls.canonicalize(next);
                if (isCanonicalVideoUrl(canonicalNext)) return canonicalNext;
                if (canonicalNext.equals(current)) return clean;
                current = canonicalNext;
                continue;
            }
            if (response.statusCode >= 200 && response.statusCode < 300 && response.body != null) {
                String extracted = extractCanonicalFromHtml(current, response.body);
                return extracted != null ? extracted : clean;
            }
            return clean;
        }
        return clean;
    }

    private static String extractCanonicalFromHtml(String baseUrl, String html) {
        for (Pattern pattern :
                new Pattern[] {
                    OG_URL_FORWARD,
                    OG_URL_REVERSED,
                    LINK_CANONICAL_FORWARD,
                    LINK_CANONICAL_REVERSED
                }) {
            Matcher matcher = pattern.matcher(html);
            if (!matcher.find()) continue;
            String raw = matcher.group(1).replace("&amp;", "&");
            String safe = resolveSafeTarget(baseUrl, raw);
            if (safe == null || isAuthGate(safe)) continue;
            String canonical = FacebookUrls.canonicalize(safe);
            if (isCanonicalVideoUrl(canonical)) return canonical;
        }
        return null;
    }

    private static String resolveSafeTarget(String baseUrl, String location) {
        if (location == null || location.isBlank()) return null;
        try {
            URI resolved = URI.create(baseUrl).resolve(location.trim());
            String scheme = resolved.getScheme();
            if (scheme == null
                    || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                    || resolved.getRawUserInfo() != null
                    || !FacebookUrls.isAllowedFacebookHost(resolved.getHost())) {
                return null;
            }
            return resolved.toASCIIString();
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static boolean isAuthGate(String url) {
        try {
            String path = URI.create(url).getRawPath();
            if (path == null) return false;
            String lower = path.toLowerCase(Locale.ROOT);
            return lower.startsWith("/login")
                    || lower.startsWith("/checkpoint")
                    || lower.startsWith("/recover")
                    || lower.startsWith("/r.php");
        } catch (IllegalArgumentException ignored) {
            return true;
        }
    }

    private static boolean isCanonicalVideoUrl(String url) {
        try {
            URI uri = URI.create(url);
            if (!FacebookUrls.isAllowedFacebookHost(uri.getHost())) return false;
            String path = uri.getRawPath();
            return path != null
                    && CANONICAL_VIDEO_PATH.matcher(path).matches()
                    && !FacebookUrls.needsRedirectResolution(url);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static final class HttpTransport implements Transport {
        @Override
        public Response fetch(String url) throws IOException {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setUseCaches(false);
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setRequestMethod("GET");
                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    return Response.redirect(code, conn.getHeaderField("Location"));
                }
                String type = conn.getContentType();
                if (code >= 200
                        && code < 300
                        && type != null
                        && type.toLowerCase(Locale.ROOT).contains("text/html")) {
                    try (InputStream in = conn.getInputStream()) {
                        return Response.ok(readBounded(in));
                    }
                }
                return new Response(code, null, null);
            } finally {
                conn.disconnect();
            }
        }

        private static String readBounded(InputStream in) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8 * 1024];
            int total = 0;
            int count;
            while (total < MAX_HTML_BYTES
                    && (count =
                                    in.read(
                                            buffer,
                                            0,
                                            Math.min(buffer.length, MAX_HTML_BYTES - total)))
                            != -1) {
                out.write(buffer, 0, count);
                total += count;
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
