package dev.middleshare;

import static org.junit.Assert.*;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class DeviceSaverTest {
    private Context context;

    @Before
    public void setup() {
        context = RuntimeEnvironment.getApplication();
        FakeProvider.reset();
    }

    @Test
    public void suggestedFileNameAndRelativeDirectoryFollowMediaTypeAndTimestamp() {
        long ts = Instant.parse("2026-12-09T01:30:45Z").toEpochMilli();
        assertEquals(
                "MiddleShare_20261209_013045.mp4",
                DeviceSaver.suggestedFileName(file(".mp4", "video/mp4"), ts));
        assertEquals(
                "MiddleShare_20261209_013045.m4a",
                DeviceSaver.suggestedFileName(file(".m4a", "audio/mp4"), ts));
        assertEquals(
                "MiddleShare_20261209_013045.jpg",
                DeviceSaver.suggestedFileName(file(".jpg", "image/jpeg"), ts));
        assertEquals(
                "MiddleShare_20261209_013045.png",
                DeviceSaver.suggestedFileName(file(".png", "image/png"), ts));

        assertEquals("Movies/MiddleShare", DeviceSaver.relativeDirectory("video/mp4"));
        assertEquals("Music/MiddleShare", DeviceSaver.relativeDirectory("audio/mp4"));
        assertEquals("Pictures/MiddleShare", DeviceSaver.relativeDirectory("image/jpeg"));
    }

    @Test
    public void createDocumentIntentSetsMimeOpenableAndSuggestedTitle() throws Exception {
        long ts = Instant.parse("2026-12-09T01:30:45Z").toEpochMilli();
        SharedFile sf = file(".jpg", "image/jpeg");
        Intent intent = DeviceSaver.createDocumentIntent(sf, ts);
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, intent.getAction());
        assertTrue(intent.hasCategory(Intent.CATEGORY_OPENABLE));
        assertEquals("image/jpeg", intent.getType());
        assertEquals(
                "MiddleShare_20261209_013045.jpg", intent.getStringExtra(Intent.EXTRA_TITLE));
    }

    @Test
    public void copyToUriWritesExactBytes() throws Exception {
        FakeProvider provider = Robolectric.setupContentProvider(FakeProvider.class, "test.docs");
        File srcFile =
                Files.createTempFile(context.getCacheDir().toPath(), "doc-src-", ".jpg").toFile();
        byte[] payload = new byte[] {10, 20, 30, 40, 50};
        Files.write(srcFile.toPath(), payload);
        File dstFile =
                Files.createTempFile(context.getCacheDir().toPath(), "doc-dst-", ".jpg").toFile();
        FakeProvider.backingFile = dstFile;

        Uri destUri = Uri.parse("content://test.docs/item/1");
        DeviceSaver.copyToUri(context, new SharedFile(context, srcFile, "image/jpeg"), destUri);
        assertArrayEquals(payload, Files.readAllBytes(dstFile.toPath()));
        assertNotNull(provider);
    }

    @Test
    public void saveToMediaStoreInsertsPendingWritesClearsPendingAndDeletesOnFailure()
            throws Exception {
        Robolectric.setupContentProvider(FakeProvider.class, MediaStore.AUTHORITY);
        File srcFile =
                Files.createTempFile(context.getCacheDir().toPath(), "ms-src-", ".mp4").toFile();
        byte[] payload = new byte[] {1, 2, 3, 4, 5, 6, 7};
        Files.write(srcFile.toPath(), payload);
        File dstFile =
                Files.createTempFile(context.getCacheDir().toPath(), "ms-dst-", ".mp4").toFile();
        FakeProvider.backingFile = dstFile;

        long ts = Instant.parse("2026-12-09T01:30:45Z").toEpochMilli();
        Uri saved =
                DeviceSaver.saveToMediaStore(
                        context, new SharedFile(context, srcFile, "video/mp4"), ts);
        assertNotNull(saved);
        assertEquals(1, FakeProvider.inserts.size());
        ContentValues inserted = FakeProvider.inserts.get(0);
        assertEquals(
                "MiddleShare_20261209_013045.mp4",
                inserted.getAsString(MediaStore.MediaColumns.DISPLAY_NAME));
        assertEquals("video/mp4", inserted.getAsString(MediaStore.MediaColumns.MIME_TYPE));
        assertEquals(
                "Movies/MiddleShare",
                inserted.getAsString(MediaStore.MediaColumns.RELATIVE_PATH));
        assertEquals(Integer.valueOf(1), inserted.getAsInteger(MediaStore.MediaColumns.IS_PENDING));
        assertArrayEquals(payload, Files.readAllBytes(dstFile.toPath()));
        assertEquals(1, FakeProvider.updates.size());
        assertEquals(
                Integer.valueOf(0),
                FakeProvider.updates.get(0).getAsInteger(MediaStore.MediaColumns.IS_PENDING));
        assertTrue(FakeProvider.deletes.isEmpty());

        File missingSrc = new File(context.getCacheDir(), "missing-" + UUID.randomUUID() + ".mp4");
        assertThrows(
                IOException.class,
                () ->
                        DeviceSaver.saveToMediaStore(
                                context, new SharedFile(context, missingSrc, "video/mp4"), ts));
        assertEquals(1, FakeProvider.deletes.size());

        FakeProvider.failUpdate = true;
        assertThrows(
                IOException.class,
                () ->
                        DeviceSaver.saveToMediaStore(
                                context, new SharedFile(context, srcFile, "video/mp4"), ts));
        assertEquals(2, FakeProvider.deletes.size());
    }

    private SharedFile file(String ext, String mime) {
        return new SharedFile(
                context,
                new File(MediaCache.sharedDirectory(context), UUID.randomUUID() + ext),
                mime);
    }

    public static final class FakeProvider extends ContentProvider {
        static final List<ContentValues> inserts = new ArrayList<>();
        static final List<ContentValues> updates = new ArrayList<>();
        static final List<Uri> deletes = new ArrayList<>();
        static File backingFile;
        static boolean failUpdate;

        static void reset() {
            inserts.clear();
            updates.clear();
            deletes.clear();
            backingFile = null;
            failUpdate = false;
        }

        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public Uri insert(Uri uri, ContentValues values) {
            inserts.add(new ContentValues(values));
            return uri.buildUpon().appendPath(String.valueOf(inserts.size())).build();
        }

        @Override
        public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
            if (failUpdate) throw new IllegalStateException("simulated publish failure");
            updates.add(new ContentValues(values));
            return 1;
        }

        @Override
        public int delete(Uri uri, String selection, String[] selectionArgs) {
            deletes.add(uri);
            return 1;
        }

        @Override
        public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            return ParcelFileDescriptor.open(
                    backingFile,
                    ParcelFileDescriptor.MODE_WRITE_ONLY
                            | ParcelFileDescriptor.MODE_CREATE
                            | ParcelFileDescriptor.MODE_TRUNCATE);
        }

        @Override
        public Cursor query(
                Uri uri,
                String[] projection,
                String selection,
                String[] selectionArgs,
                String sortOrder) {
            return null;
        }

        @Override
        public String getType(Uri uri) {
            return null;
        }
    }
}
