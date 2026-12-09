package dev.middleshare;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.annotation.RequiresApi;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Saves prepared image, video, or audio files to user-accessible device storage. */
final class DeviceSaver {
    private static final String SUBDIR = "MiddleShare";

    private DeviceSaver() {}

    static String suggestedFileName(SharedFile file, long timestampMs) {
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        String ext = MediaCache.extensionOf(file.file.getName());
        String suffix = ext == null ? "" : "." + ext;
        return "MiddleShare_" + format.format(new Date(timestampMs)) + suffix;
    }

    static String relativeDirectory(String mime) {
        if (mime != null && mime.startsWith("video/")) {
            return Environment.DIRECTORY_MOVIES + "/" + SUBDIR;
        }
        if (mime != null && mime.startsWith("audio/")) {
            return Environment.DIRECTORY_MUSIC + "/" + SUBDIR;
        }
        return Environment.DIRECTORY_PICTURES + "/" + SUBDIR;
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    static Uri mediaCollection(String mime) {
        if (mime != null && mime.startsWith("video/")) {
            return MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        }
        if (mime != null && mime.startsWith("audio/")) {
            return MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        }
        return MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    }

    static Intent createDocumentIntent(SharedFile file, long timestampMs) {
        return new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(file.mime)
                .putExtra(Intent.EXTRA_TITLE, suggestedFileName(file, timestampMs));
    }

    static void copyToUri(Context context, SharedFile source, Uri destinationUri)
            throws IOException {
        if (destinationUri == null) throw new IOException("No destination was selected.");
        try (OutputStream out = context.getContentResolver().openOutputStream(destinationUri)) {
            if (out == null) throw new IOException("Could not open destination for writing.");
            copyFileToStream(source.file, out);
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    static Uri saveToMediaStore(Context context, SharedFile source, long timestampMs)
            throws IOException {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, suggestedFileName(source, timestampMs));
        values.put(MediaStore.MediaColumns.MIME_TYPE, source.mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDirectory(source.mime));
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);

        Uri item = resolver.insert(mediaCollection(source.mime), values);
        if (item == null) throw new IOException("Could not create destination entry.");
        try {
            try (OutputStream out = resolver.openOutputStream(item)) {
                if (out == null) {
                    throw new IOException("Could not open destination for writing.");
                }
                copyFileToStream(source.file, out);
            }
            ContentValues published = new ContentValues();
            published.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(item, published, null, null);
            return item;
        } catch (IOException | RuntimeException error) {
            try {
                resolver.delete(item, null, null);
            } catch (RuntimeException ignored) {
                /* Best-effort cleanup of incomplete pending row. */
            }
            if (error instanceof IOException) throw (IOException) error;
            throw new IOException("Could not save file to device.", error);
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    static String save(Context context, SharedFile source) throws IOException {
        saveToMediaStore(context, source, System.currentTimeMillis());
        return relativeDirectory(source.mime);
    }

    private static void copyFileToStream(File source, OutputStream out) throws IOException {
        try (InputStream in = new FileInputStream(source)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
            }
            out.flush();
        }
    }
}
