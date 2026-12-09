package dev.middleshare;

import static org.junit.Assert.*;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;

@RunWith(RobolectricTestRunner.class)
// Native ImageDecoder shadows are supported through API 34, including in current Robolectric.
@Config(sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ImageProcessorTest {
    private Context context;
    private ShareProvider provider;

    @Before
    public void setup() {
        context = RuntimeEnvironment.getApplication();
        TestEnvironment.installMimeMappings();
        provider =
                Robolectric.setupContentProvider(
                        ShareProvider.class, context.getPackageName() + ".files");
        ShareProvider.directory(context).mkdirs();
    }

    private File image(Bitmap.CompressFormat format, String ext) throws IOException {
        File file = new File(ShareProvider.directory(context), UUID.randomUUID() + ext);
        Bitmap bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.TRANSPARENT);
        for (int y = 8; y < 24; y++) for (int x = 8; x < 24; x++) bitmap.setPixel(x, y, Color.RED);
        try (FileOutputStream stream = new FileOutputStream(file)) {
            assertTrue(bitmap.compress(format, 100, stream));
        }
        bitmap.recycle();
        return file;
    }

    @Test
    public void webpToJpegFlattensAlphaAndSuppliesReadableContentUri() throws Exception {
        File source = image(Bitmap.CompressFormat.WEBP_LOSSLESS, ".webp");
        SharedFile output =
                ImageProcessor.process(
                        context, ShareProvider.uriFor(context, source), Settings.Format.JPEG);
        assertEquals("image/jpeg", output.mime);
        assertEquals("content", output.uri.getScheme());
        assertEquals("image/jpeg", provider.getType(output.uri));
        Bitmap bitmap = BitmapFactory.decodeFile(output.file.getPath());
        assertEquals(24, bitmap.getWidth());
        assertEquals(24, bitmap.getHeight());
        assertFalse(bitmap.hasAlpha());
        int white = bitmap.getPixel(1, 1);
        assertTrue(Color.red(white) > 245 && Color.green(white) > 245 && Color.blue(white) > 245);
        int red = bitmap.getPixel(20, 20);
        assertTrue(Color.red(red) > 240 && Color.green(red) < 15);
        bitmap.recycle();
        try (var pfd = provider.openFile(output.uri, "r")) {
            assertTrue(pfd.getStatSize() > 0);
        }
        try (Cursor cursor = provider.query(output.uri, null, null, null, null)) {
            assertTrue(cursor.moveToFirst());
            assertTrue(
                    cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
                            .endsWith(".jpg"));
            assertEquals(
                    output.file.length(),
                    cursor.getLong(cursor.getColumnIndexOrThrow(OpenableColumns.SIZE)));
        }
    }

    @Test
    public void webpToPngPreservesAlphaAndPixels() throws Exception {
        File source = image(Bitmap.CompressFormat.WEBP_LOSSLESS, ".webp");
        SharedFile output =
                ImageProcessor.process(
                        context, ShareProvider.uriFor(context, source), Settings.Format.PNG);
        assertEquals("image/png", output.mime);
        Bitmap bitmap = BitmapFactory.decodeFile(output.file.getPath());
        assertEquals(0, Color.alpha(bitmap.getPixel(1, 1)));
        assertEquals(Color.RED, bitmap.getPixel(20, 20));
        bitmap.recycle();
    }

    @Test
    public void nonWebpIsCopiedByteForByte() throws Exception {
        File source = image(Bitmap.CompressFormat.PNG, ".png");
        byte[] expected = Files.readAllBytes(source.toPath());
        SharedFile output =
                ImageProcessor.process(
                        context, ShareProvider.uriFor(context, source), Settings.Format.JPEG);
        assertEquals("image/png", output.mime);
        assertNotEquals(source, output.file);
        assertArrayEquals(expected, Files.readAllBytes(output.file.toPath()));
        assertTrue(source.exists());
    }

    @Test
    public void actualWebpHeaderOverridesMisleadingExtension() throws Exception {
        File source = image(Bitmap.CompressFormat.WEBP_LOSSLESS, ".png");
        assertEquals(
                "image/jpeg",
                ImageProcessor.process(
                                context,
                                ShareProvider.uriFor(context, source),
                                Settings.Format.JPEG)
                        .mime);
    }

    @Test
    public void corruptImageFailsAndRemovesSpoolFile() throws Exception {
        File source = new File(ShareProvider.directory(context), UUID.randomUUID() + ".webp");
        Files.write(source.toPath(), new byte[] {1, 2, 3});
        assertThrows(
                IOException.class,
                () ->
                        ImageProcessor.process(
                                context,
                                ShareProvider.uriFor(context, source),
                                Settings.Format.JPEG));
        File[] leftovers =
                context.getCacheDir().listFiles((dir, name) -> name.startsWith("incoming-"));
        assertNotNull(leftovers);
        assertEquals(0, leftovers.length);
    }

    @Test
    public void oversizedInputIsRejectedBeforeDecoding() throws Exception {
        File source = new File(ShareProvider.directory(context), UUID.randomUUID() + ".webp");
        try (RandomAccessFile file = new RandomAccessFile(source, "rw")) {
            file.setLength(ImageProcessor.MAX_INPUT_BYTES + 1);
        }
        IOException error =
                assertThrows(
                        IOException.class,
                        () ->
                                ImageProcessor.process(
                                        context,
                                        ShareProvider.uriFor(context, source),
                                        Settings.Format.JPEG));
        assertTrue(error.getMessage().contains("64 MB"));
    }

    @Test
    public void providerRejectsWritesAndTraversal() {
        assertThrows(
                IOException.class,
                () ->
                        provider.openFile(
                                Uri.parse("content://dev.middleshare.files/../../private.jpg"),
                                "r"));
        assertThrows(
                IOException.class,
                () ->
                        provider.openFile(
                                Uri.parse("content://dev.middleshare.files/image.jpg"), "w"));
    }

    @Test
    public void cleanupExpiresOldOutputsButKeepsRecentImages() throws Exception {
        File expired = image(Bitmap.CompressFormat.PNG, ".png");
        File recent = image(Bitmap.CompressFormat.PNG, ".png");
        assertTrue(
                expired.setLastModified(
                        System.currentTimeMillis() - ImageProcessor.CACHE_LIFETIME_MS - 1000));
        ImageProcessor.cleanExpired(context);
        assertFalse(expired.exists());
        assertTrue(recent.exists());
    }

    @Test
    public void oversizedDecodedImageIsGracefullyDownscaledWithinBudget() throws Exception {
        File source = new File(ShareProvider.directory(context), UUID.randomUUID() + ".webp");
        Bitmap bitmap = Bitmap.createBitmap(5000, 4000, Bitmap.Config.ARGB_8888);
        try (FileOutputStream stream = new FileOutputStream(source)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, stream));
        } finally {
            bitmap.recycle();
        }
        SharedFile output =
                ImageProcessor.process(
                        context, ShareProvider.uriFor(context, source), Settings.Format.JPEG);
        assertEquals("image/jpeg", output.mime);
        Bitmap decoded = BitmapFactory.decodeFile(output.file.getPath());
        assertNotNull(decoded);
        try {
            long pixels = (long) decoded.getWidth() * decoded.getHeight();
            assertTrue(decoded.getWidth() > 0 && decoded.getHeight() > 0);
            assertTrue("Expected downscaled pixels <= 16M, got " + pixels, pixels <= 16_000_000L);
            double ratio = (double) decoded.getWidth() / decoded.getHeight();
            assertEquals(5000.0 / 4000.0, ratio, 0.01);
        } finally {
            decoded.recycle();
        }
    }

    @Test
    public void heifAndAvifHeaderDetectionIdentifiesModernFormatsAndIgnoresMp4AndLegacy()
            throws Exception {
        for (String brand : new String[] {"heic", "heix", "mif1", "msf1", "avif", "avis"}) {
            File major = new File(ShareProvider.directory(context), UUID.randomUUID() + ".bin");
            Files.write(major.toPath(), ftypBox(brand));
            assertTrue("Expected major brand " + brand, ImageProcessor.isHeifOrAvif(major));

            File compat = new File(ShareProvider.directory(context), UUID.randomUUID() + ".bin");
            Files.write(compat.toPath(), ftypBox("mif2", "iso8", brand));
            assertTrue("Expected compatible brand " + brand, ImageProcessor.isHeifOrAvif(compat));
        }

        File mp4 = new File(ShareProvider.directory(context), UUID.randomUUID() + ".mp4");
        Files.write(mp4.toPath(), ftypBox("isom", "mp42"));
        assertFalse(ImageProcessor.isHeifOrAvif(mp4));

        File png = image(Bitmap.CompressFormat.PNG, ".png");
        assertFalse(ImageProcessor.isHeifOrAvif(png));

        File jpg = image(Bitmap.CompressFormat.JPEG, ".jpg");
        assertFalse(ImageProcessor.isHeifOrAvif(jpg));

        File webp = image(Bitmap.CompressFormat.WEBP_LOSSLESS, ".webp");
        assertFalse(ImageProcessor.isHeifOrAvif(webp));

        File tiny = new File(ShareProvider.directory(context), UUID.randomUUID() + ".bin");
        Files.write(tiny.toPath(), new byte[] {0, 0, 0, 8, 'f', 't', 'y', 'p', 'h', 'e', 'i'});
        assertFalse(ImageProcessor.isHeifOrAvif(tiny));
    }

    @Test
    public void computeTargetSizeDownscalesToPixelBudgetAndMaxDimensionAndRejectsBombs()
            throws Exception {
        int[] budgetScaled = ImageProcessor.computeTargetSize(5000, 4000, 16_000_000L, 0);
        assertTrue(budgetScaled[0] > 0 && budgetScaled[1] > 0);
        assertTrue((long) budgetScaled[0] * budgetScaled[1] <= 16_000_000L);
        assertEquals(5000.0 / 4000.0, (double) budgetScaled[0] / budgetScaled[1], 0.01);

        int[] dimScaled = ImageProcessor.computeTargetSize(3000, 1500, 16_000_000L, 1280);
        assertArrayEquals(new int[] {1280, 640}, dimScaled);

        int[] unchanged = ImageProcessor.computeTargetSize(800, 600, 16_000_000L, 2048);
        assertArrayEquals(new int[] {800, 600}, unchanged);

        IOException err =
                assertThrows(
                        IOException.class,
                        () -> ImageProcessor.computeTargetSize(20_000, 20_000, 16_000_000L, 0));
        assertTrue(err.getMessage().contains("too large"));
    }

    @Test
    public void stripMetadataRemovesExifFromJpegWhilePreservingWhenDisabled() throws Exception {
        File plain = image(Bitmap.CompressFormat.JPEG, ".jpg");
        byte[] rawJpeg = Files.readAllBytes(plain.toPath());
        assertEquals((byte) 0xFF, rawJpeg[0]);
        assertEquals((byte) 0xD8, rawJpeg[1]);

        byte[] payload = "Exif\0\0GPS_TEST_SECRET".getBytes(StandardCharsets.US_ASCII);
        int segmentLen = payload.length + 2;
        ByteArrayOutputStream spliced = new ByteArrayOutputStream();
        spliced.write(rawJpeg, 0, 2);
        spliced.write(0xFF);
        spliced.write(0xE1);
        spliced.write((segmentLen >> 8) & 0xFF);
        spliced.write(segmentLen & 0xFF);
        spliced.write(payload);
        spliced.write(rawJpeg, 2, rawJpeg.length - 2);
        byte[] withExifBytes = spliced.toByteArray();

        File withExif = new File(ShareProvider.directory(context), UUID.randomUUID() + ".jpg");
        Files.write(withExif.toPath(), withExifBytes);

        SharedFile kept =
                ImageProcessor.process(
                        context,
                        ShareProvider.uriFor(context, withExif),
                        new ImageProcessor.Options(
                                Settings.Format.JPEG, Settings.ImageQuality.HIGH, false));
        byte[] keptBytes = Files.readAllBytes(kept.file.toPath());
        assertArrayEquals(withExifBytes, keptBytes);
        assertTrue(new String(keptBytes, StandardCharsets.US_ASCII).contains("GPS_TEST_SECRET"));

        SharedFile stripped =
                ImageProcessor.process(
                        context,
                        ShareProvider.uriFor(context, withExif),
                        new ImageProcessor.Options(
                                Settings.Format.JPEG, Settings.ImageQuality.HIGH, true));
        assertEquals("image/jpeg", stripped.mime);
        byte[] strippedBytes = Files.readAllBytes(stripped.file.toPath());
        assertFalse(
                new String(strippedBytes, StandardCharsets.US_ASCII).contains("GPS_TEST_SECRET"));
        Bitmap decoded = BitmapFactory.decodeFile(stripped.file.getPath());
        assertNotNull(decoded);
        decoded.recycle();
    }

    @Test
    public void stripMetadataOnPngKeepsPngAndAlpha() throws Exception {
        File source = image(Bitmap.CompressFormat.PNG, ".png");
        SharedFile output =
                ImageProcessor.process(
                        context,
                        ShareProvider.uriFor(context, source),
                        new ImageProcessor.Options(
                                Settings.Format.JPEG, Settings.ImageQuality.HIGH, true));
        assertEquals("image/png", output.mime);
        Bitmap decoded = BitmapFactory.decodeFile(output.file.getPath());
        assertNotNull(decoded);
        assertEquals(0, Color.alpha(decoded.getPixel(1, 1)));
        assertEquals(Color.RED, decoded.getPixel(20, 20));
        decoded.recycle();
    }

    @Test
    public void compactQualityResizesAndCompressesLargeJpeg() throws Exception {
        File source = new File(ShareProvider.directory(context), UUID.randomUUID() + ".jpg");
        Bitmap large = Bitmap.createBitmap(2000, 1000, Bitmap.Config.ARGB_8888);
        large.eraseColor(Color.BLUE);
        try (FileOutputStream out = new FileOutputStream(source)) {
            assertTrue(large.compress(Bitmap.CompressFormat.JPEG, 95, out));
        } finally {
            large.recycle();
        }
        SharedFile output =
                ImageProcessor.process(
                        context,
                        ShareProvider.uriFor(context, source),
                        new ImageProcessor.Options(
                                Settings.Format.JPEG, Settings.ImageQuality.COMPACT, false));
        assertEquals("image/jpeg", output.mime);
        Bitmap decoded = BitmapFactory.decodeFile(output.file.getPath());
        assertNotNull(decoded);
        assertTrue(Math.max(decoded.getWidth(), decoded.getHeight()) <= 1280);
        assertEquals(1280, decoded.getWidth());
        assertEquals(640, decoded.getHeight());
        decoded.recycle();
    }

    private static byte[] ftypBox(String majorBrand, String... compatBrands) {
        int size = 16 + compatBrands.length * 4;
        ByteBuffer buf = ByteBuffer.allocate(size);
        buf.putInt(size);
        buf.put("ftyp".getBytes(StandardCharsets.US_ASCII));
        buf.put(majorBrand.getBytes(StandardCharsets.US_ASCII));
        buf.putInt(0);
        for (String compat : compatBrands) {
            buf.put(compat.getBytes(StandardCharsets.US_ASCII));
        }
        return buf.array();
    }

    @Test
    public void fileAndNetworkUrisAreRejected() {
        assertThrows(
                IOException.class,
                () ->
                        ImageProcessor.process(
                                context, Uri.parse("file:///etc/passwd"), Settings.Format.JPEG));
        assertThrows(
                IOException.class,
                () ->
                        ImageProcessor.process(
                                context,
                                Uri.parse("https://example.com/image.webp"),
                                Settings.Format.JPEG));
    }
}
