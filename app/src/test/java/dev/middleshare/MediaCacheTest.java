package dev.middleshare;

import static org.junit.Assert.*;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.UUID;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class MediaCacheTest {
    private Context context;

    @Before
    public void setup() {
        context = RuntimeEnvironment.getApplication();
    }

    @Test
    public void stagesFileIntoCanonicalUuidNameAndResolvesSafely() throws Exception {
        File source = Files.createTempFile(context.getCacheDir().toPath(), "stage-", ".tmp").toFile();
        Files.write(source.toPath(), new byte[] {1, 2, 3, 4});

        SharedFile staged = MediaCache.stageFile(context, source, ".mp4", "video/mp4");
        assertFalse(source.exists());
        assertTrue(staged.file.isFile());
        assertEquals(MediaCache.sharedDirectory(context), staged.file.getParentFile());
        assertTrue(MediaCache.isCachedFileName(staged.file.getName()));
        assertEquals("video/mp4", staged.mime);
        assertEquals(staged.file, MediaCache.resolveSharedFile(context, staged.file.getName()));
    }

    @Test
    public void rejectsTraversalInvalidNamesMissingFilesAndDirectories() throws Exception {
        File dir = new File(MediaCache.sharedDirectory(context), UUID.randomUUID() + ".mp4");
        assertTrue(dir.mkdirs());
        File outside = new File(context.getCacheDir(), UUID.randomUUID() + ".mp4");
        Files.write(outside.toPath(), new byte[] {1});

        for (String bad :
                new String[] {
                    null,
                    "",
                    "../" + outside.getName(),
                    "not-a-uuid.mp4",
                    UUID.randomUUID() + ".mp4",
                    dir.getName(),
                    UUID.randomUUID().toString()
                }) {
            assertThrows(
                    "Should reject " + bad,
                    FileNotFoundException.class,
                    () -> MediaCache.resolveSharedFile(context, bad));
        }
    }

    @Test
    public void mimeLookupRequiresExtensionDotAndSupportsKnownImagesAndVideos() {
        assertNull(MediaCache.mimeForVideo("mp4"));
        assertNull(MediaCache.mimeForVideo(".mp4"));
        assertNull(MediaCache.mimeForVideo("video."));
        assertNull(MediaCache.mimeForVideo("video.txt"));
        assertEquals("video/mp4", MediaCache.mimeForVideo("video.mp4"));
        assertEquals("video/mp4", MediaCache.mimeForVideo("CLIP.M4V"));
        assertEquals("video/x-matroska", MediaCache.mimeForVideo("video.mkv"));
        assertEquals("video/webm", MediaCache.mimeForVideo("video.webm"));

        assertNull(MediaCache.mimeForMedia("jpg"));
        assertNull(MediaCache.mimeForMedia("document.pdf"));
        assertEquals("image/jpeg", MediaCache.mimeForMedia("photo.jpg"));
        assertEquals("image/png", MediaCache.mimeForMedia("photo.PNG"));
        assertEquals("image/webp", MediaCache.mimeForMedia("photo.webp"));
        assertEquals("video/mp4", MediaCache.mimeForMedia("clip.mp4"));

        assertNull(MediaCache.mimeForAudio("m4a"));
        assertNull(MediaCache.mimeForAudio("audio.txt"));
        assertEquals("audio/mp4", MediaCache.mimeForAudio("track.m4a"));
        assertEquals("audio/mpeg", MediaCache.mimeForAudio("track.MP3"));
        assertEquals("audio/opus", MediaCache.mimeForAudio("track.opus"));
        assertEquals("audio/ogg", MediaCache.mimeForAudio("track.ogg"));
        assertEquals("audio/mp4", MediaCache.mimeForDownload("video.m4a"));
        assertEquals("video/mp4", MediaCache.mimeForDownload("video.mp4"));
        assertEquals("audio/mp4", MediaCache.mimeForMedia("track.m4a"));
    }

    @Test
    public void extensionForImageMimeMapsKnownTypesAndRejectsUnknown() throws Exception {
        assertEquals(".jpg", MediaCache.extensionForImageMime("image/jpeg"));
        assertEquals(".png", MediaCache.extensionForImageMime("image/png"));
        assertEquals(".webp", MediaCache.extensionForImageMime("image/webp"));
        assertThrows(IOException.class, () -> MediaCache.extensionForImageMime("application/pdf"));
    }

    @Test
    public void sizeAndDeleteTreeHandleNestedDirectories() throws Exception {
        File tree =
                Files.createTempDirectory(context.getCacheDir().toPath(), "cache-tree-").toFile();
        File nested = new File(tree, "sub");
        assertTrue(nested.mkdirs());
        Files.write(new File(tree, "a.bin").toPath(), new byte[10]);
        Files.write(new File(nested, "b.bin").toPath(), new byte[15]);

        assertEquals(25L, MediaCache.size(tree));
        MediaCache.deleteTree(tree);
        assertFalse(tree.exists());
    }

    @Test
    public void cleanExpiredRemovesOldSharedFilesAndVideoWorkDirsUsingClock() throws Exception {
        File sharedDir = MediaCache.sharedDirectory(context);
        assertTrue(sharedDir.mkdirs() || sharedDir.isDirectory());
        File expiredFile = new File(sharedDir, UUID.randomUUID() + ".png");
        File recentFile = new File(sharedDir, UUID.randomUUID() + ".png");
        Files.write(expiredFile.toPath(), new byte[] {1});
        Files.write(recentFile.toPath(), new byte[] {2});

        File expiredWork = new File(context.getCacheDir(), "video-" + UUID.randomUUID());
        File recentWork = new File(context.getCacheDir(), "video-" + UUID.randomUUID());
        assertTrue(expiredWork.mkdirs());
        assertTrue(recentWork.mkdirs());
        Files.write(new File(expiredWork, "part").toPath(), new byte[] {3});
        Files.write(new File(recentWork, "part").toPath(), new byte[] {4});

        long now = 1_700_000_000_000L;
        assertTrue(expiredFile.setLastModified(now - MediaCache.CACHE_LIFETIME_MS - 1));
        assertTrue(recentFile.setLastModified(now - MediaCache.CACHE_LIFETIME_MS + 1000));
        assertTrue(expiredWork.setLastModified(now - MediaCache.CACHE_LIFETIME_MS - 1));
        assertTrue(recentWork.setLastModified(now - MediaCache.CACHE_LIFETIME_MS + 1000));

        MediaCache.cleanExpired(context, now);

        assertFalse(expiredFile.exists());
        assertTrue(recentFile.exists());
        assertFalse(expiredWork.exists());
        assertTrue(recentWork.exists());
    }
}
