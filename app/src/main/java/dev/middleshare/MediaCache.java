package dev.middleshare;

import android.content.Context;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Owns Media Cache staging, canonical path checks, media MIME mapping, and cache expiration.
 */
final class MediaCache {
    static final long CACHE_LIFETIME_MS = 24L * 60 * 60 * 1000;
    private static final String SHARED_DIR_NAME = "shared-images";
    private static final String CACHED_FILE_REGEX = "[a-f0-9\\-]{36}\\.[a-z0-9]{1,10}";
    private static final String VIDEO_WORK_DIR_REGEX = "video-[a-f0-9\\-]{36}";

    private static final Map<String, String> VIDEO_MIMES =
            Map.of(
                    "mp4", "video/mp4",
                    "m4v", "video/mp4",
                    "mkv", "video/x-matroska",
                    "webm", "video/webm",
                    "mov", "video/quicktime",
                    "avi", "video/x-msvideo",
                    "flv", "video/x-flv",
                    "ts", "video/mp2t",
                    "ogv", "video/ogg");

    private static final Map<String, String> AUDIO_MIMES =
            Map.of(
                    "m4a", "audio/mp4",
                    "mp3", "audio/mpeg",
                    "opus", "audio/opus",
                    "ogg", "audio/ogg",
                    "aac", "audio/aac",
                    "wav", "audio/wav",
                    "flac", "audio/flac");

    private static final Map<String, String> IMAGE_MIMES =
            Map.of(
                    "jpg", "image/jpeg",
                    "jpeg", "image/jpeg",
                    "png", "image/png",
                    "webp", "image/webp",
                    "gif", "image/gif",
                    "heic", "image/heic",
                    "heif", "image/heif",
                    "avif", "image/avif");

    private static final Map<String, String> IMAGE_EXTENSIONS =
            Map.of(
                    "image/jpeg", ".jpg",
                    "image/png", ".png",
                    "image/webp", ".webp",
                    "image/gif", ".gif",
                    "image/heic", ".heic",
                    "image/heif", ".heif",
                    "image/avif", ".avif");

    private MediaCache() {}

    static File sharedDirectory(Context context) {
        return new File(context.getCacheDir(), SHARED_DIR_NAME);
    }

    static boolean isCachedFileName(String name) {
        return name != null && name.matches(CACHED_FILE_REGEX);
    }

    static File newOutputFile(Context context, String extension) throws IOException {
        if (extension == null || !extension.matches("\\.[a-z0-9]{1,10}")) {
            throw new IOException("Unsupported cached file extension.");
        }
        File root = sharedDirectory(context);
        if (!root.isDirectory() && !root.mkdirs()) {
            throw new IOException("Cannot create temporary media storage.");
        }
        return new File(root, UUID.randomUUID() + extension.toLowerCase(Locale.ROOT));
    }

    static SharedFile stageFile(Context context, File source, String extension, String mime)
            throws IOException {
        if (mime == null || mime.isBlank()) {
            throw new IOException("Cannot prepare media with unknown type.");
        }
        File target = newOutputFile(context, extension);
        if (!source.renameTo(target)) {
            throw new IOException("Cannot prepare the file for sharing.");
        }
        return new SharedFile(context, target, mime);
    }

    static File resolveSharedFile(Context context, String name) throws FileNotFoundException {
        if (!isCachedFileName(name)) {
            throw new FileNotFoundException("Invalid file URI");
        }
        try {
            File root = sharedDirectory(context).getCanonicalFile();
            File file = new File(root, name).getCanonicalFile();
            if (!root.equals(file.getParentFile()) || !file.isFile()) {
                throw new FileNotFoundException("File is no longer available");
            }
            return file;
        } catch (IOException e) {
            throw new FileNotFoundException("File is no longer available");
        }
    }

    static String extensionOf(String name) {
        if (name == null) return null;
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) return null;
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    static String mimeForVideo(String name) {
        String ext = extensionOf(name);
        return ext == null ? null : VIDEO_MIMES.get(ext);
    }

    static String mimeForAudio(String name) {
        String ext = extensionOf(name);
        return ext == null ? null : AUDIO_MIMES.get(ext);
    }

    static String mimeForDownload(String name) {
        String video = mimeForVideo(name);
        return video != null ? video : mimeForAudio(name);
    }

    static String mimeForImage(String name) {
        String ext = extensionOf(name);
        return ext == null ? null : IMAGE_MIMES.get(ext);
    }

    static String mimeForMedia(String name) {
        String download = mimeForDownload(name);
        return download != null ? download : mimeForImage(name);
    }

    static String extensionForImageMime(String mime) throws IOException {
        if (mime == null || !mime.startsWith("image/")) {
            throw new IOException("This image format is not supported yet.");
        }
        String known = IMAGE_EXTENSIONS.get(mime);
        if (known != null) return known;
        String ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
        if (ext == null || !ext.matches("[a-z0-9]{1,10}")) {
            throw new IOException("This image format is not supported yet.");
        }
        return "." + ext;
    }

    static long size(File file) {
        if (!file.isDirectory()) return file.length();
        long total = 0;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) total += size(child);
        }
        return total;
    }

    static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        file.delete();
    }

    static void cleanExpired(Context context) {
        cleanExpired(context, System.currentTimeMillis());
    }

    static void cleanExpired(Context context, long nowMs) {
        long cutoff = nowMs - CACHE_LIFETIME_MS;
        File[] files = sharedDirectory(context).listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.lastModified() < cutoff) file.delete();
            }
        }
        File[] jobs =
                context.getCacheDir().listFiles((dir, name) -> name.matches(VIDEO_WORK_DIR_REGEX));
        if (jobs != null) {
            for (File job : jobs) {
                if (job.lastModified() < cutoff) deleteTree(job);
            }
        }
    }
}
