package dev.middleshare;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;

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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AnimatedWebpGifTest {
    private Context context;

    @Before
    public void setup() {
        context = RuntimeEnvironment.getApplication();
        TestEnvironment.installMimeMappings();
        Robolectric.setupContentProvider(ShareProvider.class, context.getPackageName() + ".files");
        ShareProvider.directory(context).mkdirs();
    }

    @Test
    public void detectsAnimatedWebpAndIgnoresStaticWebpAndOtherFormats() throws Exception {
        File animFile = writeSampleAnimatedWebp();
        assertTrue(AnimatedWebpDecoder.isAnimatedWebp(animFile));

        File staticWebp = writeStaticBitmap(32, 32, Color.GREEN, Bitmap.CompressFormat.WEBP_LOSSLESS, ".webp");
        assertFalse(AnimatedWebpDecoder.isAnimatedWebp(staticWebp));

        File png = writeStaticBitmap(32, 32, Color.GREEN, Bitmap.CompressFormat.PNG, ".png");
        assertFalse(AnimatedWebpDecoder.isAnimatedWebp(png));

        File jpg = writeStaticBitmap(32, 32, Color.GREEN, Bitmap.CompressFormat.JPEG, ".jpg");
        assertFalse(AnimatedWebpDecoder.isAnimatedWebp(jpg));

        File truncated = new File(ShareProvider.directory(context), UUID.randomUUID() + ".webp");
        Files.write(truncated.toPath(), new byte[] {'R', 'I', 'F', 'F', 4, 0, 0, 0});
        assertFalse(AnimatedWebpDecoder.isAnimatedWebp(truncated));
    }

    @Test
    public void decodesAllFramesWithExactDurationsAndCompositing() throws Exception {
        File animFile = writeSampleAnimatedWebp();
        AnimatedWebpDecoder.Animation animation = AnimatedWebpDecoder.decode(animFile, 640);
        try {
            assertEquals(32, animation.width);
            assertEquals(32, animation.height);
            assertEquals(0, animation.loopCount);
            assertEquals(2, animation.frames.size());

            AnimatedWebpDecoder.Frame first = animation.frames.get(0);
            assertEquals(120, first.durationMs);
            assertTrue(Color.red(first.bitmap.getPixel(16, 16)) > 230);

            AnimatedWebpDecoder.Frame second = animation.frames.get(1);
            assertEquals(200, second.durationMs);
            assertEquals(0, Color.alpha(second.bitmap.getPixel(1, 1)));
            assertTrue(Color.blue(second.bitmap.getPixel(16, 16)) > 230);
        } finally {
            animation.recycle();
        }
    }

    @Test
    public void gifEncoderProducesValidDecodableGif89aWithLoopAndFrameDelays() throws Exception {
        File animFile = writeSampleAnimatedWebp();
        AnimatedWebpDecoder.Animation animation = AnimatedWebpDecoder.decode(animFile, 640);
        File out = new File(ShareProvider.directory(context), UUID.randomUUID() + ".gif");
        try {
            GifEncoder.encode(animation, out);
        } finally {
            animation.recycle();
        }
        byte[] bytes = Files.readAllBytes(out.toPath());
        assertEquals("GIF89a", new String(bytes, 0, 6, StandardCharsets.US_ASCII));
        assertEquals((byte) 0x3B, bytes[bytes.length - 1]);
        assertTrue(new String(bytes, StandardCharsets.ISO_8859_1).contains("NETSCAPE2.0"));

        java.util.List<Integer> delays = extractGifDelays(bytes);
        assertEquals(java.util.List.of(12, 20), delays);

        Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        assertNotNull(decoded);
        assertEquals(32, decoded.getWidth());
        assertEquals(32, decoded.getHeight());
        assertTrue(Color.red(decoded.getPixel(16, 16)) > 200);
        decoded.recycle();
    }

    @Test
    public void imageProcessorConvertsAnimatedWebpToGifWhenEnabledAndStillWhenDisabled()
            throws Exception {
        File animFile = writeSampleAnimatedWebp();
        SharedFile gifOut =
                ImageProcessor.process(
                        context,
                        ShareProvider.uriFor(context, animFile),
                        new ImageProcessor.Options(
                                Settings.Format.JPEG, Settings.ImageQuality.HIGH, false, true));
        assertEquals("image/gif", gifOut.mime);
        assertTrue(gifOut.file.getName().endsWith(".gif"));
        byte[] gifBytes = Files.readAllBytes(gifOut.file.toPath());
        assertEquals("GIF89a", new String(gifBytes, 0, 6, StandardCharsets.US_ASCII));

        SharedFile stillOut =
                ImageProcessor.process(
                        context,
                        ShareProvider.uriFor(context, animFile),
                        new ImageProcessor.Options(
                                Settings.Format.JPEG, Settings.ImageQuality.HIGH, false, false));
        assertEquals("image/jpeg", stillOut.mime);
        assertTrue(stillOut.file.getName().endsWith(".jpg"));
    }

    @Test
    public void gifEncoderUsesDisposalClearAndHandlesLzwCodeSizeBumpBeforeEoi() throws Exception {
        // 1. Disposal method 2 must be set on every GCE frame (opaque 0x08, transparent 0x09).
        File animFile = writeSampleAnimatedWebp();
        AnimatedWebpDecoder.Animation sample = AnimatedWebpDecoder.decode(animFile, 640);
        File sampleGif = new File(ShareProvider.directory(context), UUID.randomUUID() + ".gif");
        try {
            GifEncoder.encode(sample, sampleGif);
        } finally {
            sample.recycle();
        }
        byte[] sampleBytes = Files.readAllBytes(sampleGif.toPath());
        java.util.List<Integer> gcePacked = extractGifGcePacked(sampleBytes);
        assertEquals(2, gcePacked.size());
        for (int packed : gcePacked) {
            assertEquals(0x08, packed & 0x1C);
        }

        // 2. Hit nextCode == 512 right before final prefix + EOI on both first cycle (15x17 = 255 px)
        //    and Reset 5 with bitCount == 7 before EOI (389x50 = 19,450 px).
        for (int[] dims : new int[][] {{15, 17}, {389, 50}}) {
            int w = dims[0];
            int h = dims[1];
            Bitmap frame = createEulerianPaletteBitmap(w, h);
            AnimatedWebpDecoder.Animation anim =
                    new AnimatedWebpDecoder.Animation(
                            w,
                            h,
                            0,
                            java.util.Collections.singletonList(
                                    new AnimatedWebpDecoder.Frame(frame, 100)));
            File out = new File(ShareProvider.directory(context), UUID.randomUUID() + ".gif");
            try {
                GifEncoder.encode(anim, out);
            } finally {
                anim.recycle();
            }
            byte[] gifBytes = Files.readAllBytes(out.toPath());
            assertStrictGifLzwStreamValid(gifBytes, w * h);
            Bitmap decoded = BitmapFactory.decodeByteArray(gifBytes, 0, gifBytes.length);
            assertNotNull(decoded);
            assertEquals(w, decoded.getWidth());
            assertEquals(h, decoded.getHeight());
            decoded.recycle();
        }
    }

    private static Bitmap createEulerianPaletteBitmap(int width, int height) {
        int[] palette = new int[216];
        int p = 0;
        for (int r = 0; r < 6; r++) {
            for (int g = 0; g < 6; g++) {
                for (int b = 0; b < 6; b++) {
                    palette[p++] = Color.rgb(r * 51, g * 51, b * 51);
                }
            }
        }
        boolean[][] used = new boolean[216][216];
        int[] pixels = new int[width * height];
        int cur = 0;
        pixels[0] = palette[cur];
        for (int i = 1; i < pixels.length; i++) {
            int next = -1;
            for (int step = 1; step < 216; step++) {
                int candidate = (cur + step) % 216;
                if (!used[cur][candidate]) {
                    next = candidate;
                    break;
                }
            }
            assertTrue("Exhausted unique color pairs at index " + i, next >= 0);
            used[cur][next] = true;
            cur = next;
            pixels[i] = palette[cur];
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
        return bitmap;
    }

    private static java.util.List<Integer> extractGifGcePacked(byte[] bytes) {
        java.util.List<Integer> packed = new java.util.ArrayList<>();
        for (int i = 0; i + 7 < bytes.length; i++) {
            if (bytes[i] == 0x21
                    && (bytes[i + 1] & 0xFF) == 0xF9
                    && (bytes[i + 2] & 0xFF) == 0x04) {
                packed.add(bytes[i + 3] & 0xFF);
            }
        }
        return packed;
    }

    private static void assertStrictGifLzwStreamValid(byte[] bytes, int expectedPixels) {
        int pos = -1;
        for (int i = 0; i + 10 < bytes.length; i++) {
            if (bytes[i] == 0x2C) {
                pos = i + 10 + (256 * 3);
                break;
            }
        }
        assertTrue("Image descriptor not found", pos > 0 && pos < bytes.length);
        int minCodeSize = bytes[pos++] & 0xFF;
        assertEquals(8, minCodeSize);

        ByteArrayOutputStream lzwData = new ByteArrayOutputStream();
        while (pos < bytes.length) {
            int blockLen = bytes[pos++] & 0xFF;
            if (blockLen == 0) break;
            lzwData.write(bytes, pos, blockLen);
            pos += blockLen;
        }
        byte[] stream = lzwData.toByteArray();
        int totalBits = stream.length * 8;
        int bitPos = 0;

        final int clearCode = 1 << minCodeSize;
        final int eoiCode = clearCode + 1;
        int codeSize = minCodeSize + 1;
        int nextCode = eoiCode + 1;
        int maxCode = 1 << codeSize;
        int[] codeLens = new int[4096];
        for (int c = 0; c < clearCode; c++) codeLens[c] = 1;

        int prevCode = -1;
        int decodedPixels = 0;
        boolean sawEoi = false;
        while (bitPos + codeSize <= totalBits) {
            int code = 0;
            for (int b = 0; b < codeSize; b++) {
                int idx = bitPos + b;
                code |= (((stream[idx >> 3] & 0xFF) >> (idx & 7)) & 1) << b;
            }
            bitPos += codeSize;
            if (code == clearCode) {
                codeSize = minCodeSize + 1;
                nextCode = eoiCode + 1;
                maxCode = 1 << codeSize;
                prevCode = -1;
                continue;
            }
            if (code == eoiCode) {
                sawEoi = true;
                break;
            }
            int entryLen;
            if (code < nextCode) {
                entryLen = codeLens[code];
            } else if (code == nextCode && prevCode >= 0) {
                entryLen = codeLens[prevCode] + 1;
            } else {
                fail("Invalid LZW code " + code + " at nextCode=" + nextCode);
                return;
            }
            decodedPixels += entryLen;
            if (prevCode >= 0 && nextCode < 4096) {
                codeLens[nextCode] = codeLens[prevCode] + 1;
                nextCode++;
                if (nextCode == maxCode && codeSize < 12) {
                    codeSize++;
                    maxCode = 1 << codeSize;
                }
            }
            prevCode = code;
        }
        assertTrue("Missing or truncated EOI code at codeSize=" + codeSize, sawEoi);
        assertEquals(expectedPixels, decodedPixels);
    }

    private File writeStaticBitmap(
            int width, int height, int color, Bitmap.CompressFormat fmt, String ext)
            throws Exception {
        File file = new File(ShareProvider.directory(context), UUID.randomUUID() + ext);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        try (FileOutputStream out = new FileOutputStream(file)) {
            assertTrue(bitmap.compress(fmt, 100, out));
        } finally {
            bitmap.recycle();
        }
        return file;
    }

    private File writeSampleAnimatedWebp() throws Exception {
        Bitmap f1 = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        f1.eraseColor(Color.RED);
        byte[] vp8l1 = extractFrameSubChunk(f1);
        f1.recycle();

        Bitmap f2 = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        f2.eraseColor(Color.BLUE);
        byte[] vp8l2 = extractFrameSubChunk(f2);
        f2.recycle();

        ByteArrayOutputStream body = new ByteArrayOutputStream();
        // VP8X (anim + alpha flags, 32x32)
        byte[] vp8x = new byte[10];
        vp8x[0] = 0x12;
        putLe24(vp8x, 4, 32 - 1);
        putLe24(vp8x, 7, 32 - 1);
        writeChunk(body, "VP8X", vp8x);

        // ANIM (transparent background, loop = 0)
        byte[] anim = new byte[6];
        writeChunk(body, "ANIM", anim);

        // ANMF 1: (0,0), 32x32, 120ms, dispose to background (bit 0 = 1), blend = yes (bit 1 = 0)
        writeChunk(body, "ANMF", buildAnmfPayload(0, 0, 32, 32, 120, 0x01, vp8l1));

        // ANMF 2: (8,8), 16x16, 200ms, dispose = 0, do-not-blend = 1 (0x02)
        writeChunk(body, "ANMF", buildAnmfPayload(8, 8, 16, 16, 200, 0x02, vp8l2));

        byte[] content = body.toByteArray();
        ByteArrayOutputStream riff = new ByteArrayOutputStream();
        riff.write("RIFF".getBytes(StandardCharsets.US_ASCII));
        putLe32(riff, content.length + 4);
        riff.write("WEBP".getBytes(StandardCharsets.US_ASCII));
        riff.write(content);

        File file = new File(ShareProvider.directory(context), UUID.randomUUID() + ".webp");
        Files.write(file.toPath(), riff.toByteArray());
        return file;
    }

    private static byte[] extractFrameSubChunk(Bitmap bitmap) throws Exception {
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, encoded));
        byte[] data = encoded.toByteArray();
        int pos = 12;
        while (pos + 8 <= data.length) {
            String fourCc = new String(data, pos, 4, StandardCharsets.US_ASCII);
            int size =
                    (data[pos + 4] & 0xFF)
                            | ((data[pos + 5] & 0xFF) << 8)
                            | ((data[pos + 6] & 0xFF) << 16)
                            | ((data[pos + 7] & 0xFF) << 24);
            int padded = size + (size & 1);
            if ("VP8L".equals(fourCc) || "VP8 ".equals(fourCc)) {
                ByteArrayOutputStream sub = new ByteArrayOutputStream();
                sub.write(data, pos, 8 + padded);
                return sub.toByteArray();
            }
            pos += 8 + padded;
        }
        throw new AssertionError("No VP8L/VP8 chunk found");
    }

    private static byte[] buildAnmfPayload(
            int x, int y, int width, int height, int durationMs, int flags, byte[] bitstreamChunk)
            throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] header = new byte[16];
        putLe24(header, 0, x / 2);
        putLe24(header, 3, y / 2);
        putLe24(header, 6, width - 1);
        putLe24(header, 9, height - 1);
        putLe24(header, 12, durationMs);
        header[15] = (byte) flags;
        out.write(header);
        out.write(bitstreamChunk);
        return out.toByteArray();
    }

    private static void writeChunk(ByteArrayOutputStream out, String fourCc, byte[] payload)
            throws Exception {
        out.write(fourCc.getBytes(StandardCharsets.US_ASCII));
        putLe32(out, payload.length);
        out.write(payload);
        if ((payload.length & 1) != 0) out.write(0);
    }

    private static void putLe24(byte[] dst, int offset, int value) {
        dst[offset] = (byte) (value & 0xFF);
        dst[offset + 1] = (byte) ((value >> 8) & 0xFF);
        dst[offset + 2] = (byte) ((value >> 16) & 0xFF);
    }

    private static void putLe32(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 24) & 0xFF);
    }

    private static java.util.List<Integer> extractGifDelays(byte[] bytes) {
        java.util.List<Integer> delays = new java.util.ArrayList<>();
        for (int i = 0; i + 7 < bytes.length; i++) {
            if (bytes[i] == 0x21
                    && (bytes[i + 1] & 0xFF) == 0xF9
                    && (bytes[i + 2] & 0xFF) == 0x04) {
                int cs = (bytes[i + 4] & 0xFF) | ((bytes[i + 5] & 0xFF) << 8);
                delays.add(cs);
            }
        }
        return delays;
    }
}
