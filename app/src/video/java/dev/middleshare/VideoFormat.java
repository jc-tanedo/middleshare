package dev.middleshare;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/** Metadata only; no direct media URLs or format IDs are persisted between shares. */
final class VideoFormat {
    final String id;
    final boolean needsAudio;
    final int height;
    final String label;

    private VideoFormat(String id, boolean needsAudio, int height, String label) {
        this.id = id;
        this.needsAudio = needsAudio;
        this.height = height;
        this.label = label;
    }

    static List<VideoFormat> parse(String json) throws IOException {
        if (json == null || json.length() > 16 * 1024 * 1024)
            throw new IOException("Format information is too large. Try a preset.");
        try {
            JSONObject root = new JSONObject(json);
            JSONArray entries = root.optJSONArray("entries");
            if (entries != null && entries.length() > 0 && entries.optJSONObject(0) != null)
                root = entries.getJSONObject(0);
            if (root.optBoolean("is_live") || root.optBoolean("is_upcoming"))
                throw new IOException("Live and upcoming videos are not supported.");
            JSONArray formats = root.optJSONArray("formats");
            ArrayList<VideoFormat> result = new ArrayList<>();
            HashSet<String> ids = new HashSet<>();
            if (formats != null)
                for (int i = 0; i < formats.length(); i++) {
                    JSONObject f = formats.optJSONObject(i);
                    if (f == null) continue;
                    String id = f.optString("format_id", "");
                    String codec = f.isNull("vcodec") ? "" : f.optString("vcodec", "");
                    String acodec = f.isNull("acodec") ? "" : f.optString("acodec", "");
                    String ext = inferExtension(f);
                    if (!VideoQuality.isValidFormatId(id)
                            || "none".equalsIgnoreCase(codec)
                            || "images".equalsIgnoreCase(codec)
                            || f.optBoolean("has_drm")
                            || ext == null
                            || MediaCache.mimeForVideo("video." + ext) == null
                            || !ids.add(id)) continue;
                    int height = Math.max(0, f.optInt("height"));
                    boolean needsAudio = "none".equalsIgnoreCase(acodec);
                    boolean knownCodec = !codec.isEmpty() && !"unknown".equalsIgnoreCase(codec);
                    String resolution = resolutionLabel(height, id);
                    StringBuilder label = new StringBuilder(resolution).append(" · ").append(ext);
                    if (knownCodec) label.append(" · ").append(codec);
                    double fps = f.optDouble("fps", 0);
                    if (fps > 0)
                        label.append(String.format(Locale.getDefault(), " · %.0f fps", fps));
                    double bytes = f.optDouble("filesize", 0);
                    boolean approximate = false;
                    if (bytes <= 0) {
                        bytes = f.optDouble("filesize_approx", 0);
                        approximate = true;
                    }
                    if (Double.isFinite(bytes) && bytes > 0)
                        label.append(
                                String.format(
                                        Locale.getDefault(),
                                        " · %s%.1f MB%s",
                                        approximate ? "~" : "",
                                        bytes / (1024 * 1024),
                                        needsAudio ? " video" : ""));
                    label.append(needsAudio ? " + audio" : " · includes audio");
                    result.add(new VideoFormat(id, needsAudio, height, label.toString()));
                }
            result.sort(
                    Comparator.comparingInt((VideoFormat f) -> f.height)
                            .thenComparingInt(VideoFormat::qualityRank)
                            .reversed());
            if (result.isEmpty())
                throw new IOException(
                        "No selectable video formats were found. Try a preset or another link.");
            return result;
        } catch (JSONException e) {
            throw new IOException("Couldn’t read video formats. Try a preset or another link.");
        }
    }

    private static int qualityRank(VideoFormat format) {
        if ("hd".equalsIgnoreCase(format.id)) return 2;
        if ("sd".equalsIgnoreCase(format.id)) return 1;
        return 0;
    }

    private static String resolutionLabel(int height, String id) {
        if (height > 0) return height + "p";
        if ("hd".equalsIgnoreCase(id) || "sd".equalsIgnoreCase(id))
            return id.toUpperCase(Locale.ROOT);
        return "Unknown resolution";
    }

    private static String inferExtension(JSONObject format) {
        String ext = format.isNull("ext") ? "" : format.optString("ext", "").trim();
        if (!ext.isEmpty()) return ext.toLowerCase(Locale.ROOT);
        String url = format.optString("url", "");
        if (url.isEmpty()) return null;
        try {
            String path = URI.create(url).getPath();
            return path == null ? null : MediaCache.extensionOf(path);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    @Override
    public String toString() {
        return label;
    }
}
