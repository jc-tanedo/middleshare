package dev.middleshare;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Decodes RFC 9649 animated WebP RIFF containers frame by frame without external libraries. */
final class AnimatedWebpDecoder {
    static final int MAX_FRAMES = 150;
    static final int MAX_CANVAS_PIXELS = 4_000_000;
    static final int MAX_GIF_DIMENSION = 640;

    static final class Frame {
        final Bitmap bitmap;
        final int durationMs;

        Frame(Bitmap bitmap, int durationMs) {
            this.bitmap = bitmap;
            this.durationMs = durationMs;
        }
    }

    static final class Animation {
        final int width;
        final int height;
        final int loopCount;
        final List<Frame> frames;

        Animation(int width, int height, int loopCount, List<Frame> frames) {
            this.width = width;
            this.height = height;
            this.loopCount = loopCount;
            this.frames = frames;
        }

        void recycle() {
            for (Frame frame : frames) {
                if (frame.bitmap != null && !frame.bitmap.isRecycled()) {
                    frame.bitmap.recycle();
                }
            }
        }
    }

    private AnimatedWebpDecoder() {}

    static boolean isAnimatedWebp(File input) throws IOException {
        if (input == null || !input.isFile() || input.length() < 20) return false;
        byte[] head = readBounded(input, 4096);
        if (!isWebpHeader(head, head.length)) return false;
        int pos = 12;
        boolean hasAnimChunk = false;
        boolean hasAnmfChunk = false;
        while (pos + 8 <= head.length) {
            String fourCc = fourCc(head, pos);
            int size = readLe32Int(head, pos + 4);
            if (size < 0) return false;
            int payloadStart = pos + 8;
            if ("VP8X".equals(fourCc) && payloadStart + 1 <= head.length) {
                if ((head[payloadStart] & 0x02) != 0) return true;
            } else if ("ANIM".equals(fourCc)) {
                hasAnimChunk = true;
            } else if ("ANMF".equals(fourCc)) {
                hasAnmfChunk = true;
                if (hasAnimChunk) return true;
            }
            long padded = (long) size + (size & 1);
            if (payloadStart + padded > head.length || pos + 8 + padded <= pos) break;
            pos = (int) (payloadStart + padded);
        }
        return hasAnimChunk && hasAnmfChunk;
    }

    static Animation decode(File input, int maxDimension) throws IOException {
        long length = input.length();
        if (length < 20 || length > ImageProcessor.MAX_INPUT_BYTES) {
            throw new IOException("Animated WebP file size is out of bounds.");
        }
        byte[] data = readBounded(input, (int) length);
        if (!isWebpHeader(data, data.length)) {
            throw new IOException("Not a valid WebP container.");
        }

        int canvasWidth = 0;
        int canvasHeight = 0;
        int loopCount = 0;
        int bgColorArgb = Color.TRANSPARENT;

        List<Integer> anmfOffsets = new ArrayList<>();
        List<Integer> anmfLengths = new ArrayList<>();

        int pos = 12;
        while (pos + 8 <= data.length) {
            String fourCc = fourCc(data, pos);
            long chunkSize = readLe32Unsigned(data, pos + 4);
            int payloadStart = pos + 8;
            if (chunkSize > data.length - payloadStart) break;
            int size = (int) chunkSize;
            if ("VP8X".equals(fourCc) && size >= 10) {
                canvasWidth = readLe24(data, payloadStart + 4) + 1;
                canvasHeight = readLe24(data, payloadStart + 7) + 1;
            } else if ("ANIM".equals(fourCc) && size >= 6) {
                int b = data[payloadStart] & 0xFF;
                int g = data[payloadStart + 1] & 0xFF;
                int r = data[payloadStart + 2] & 0xFF;
                int a = data[payloadStart + 3] & 0xFF;
                bgColorArgb = (a << 24) | (r << 16) | (g << 8) | b;
                loopCount = (data[payloadStart + 4] & 0xFF) | ((data[payloadStart + 5] & 0xFF) << 8);
            } else if ("ANMF".equals(fourCc) && size > 16) {
                if (anmfOffsets.size() >= MAX_FRAMES) {
                    throw new IOException("Animated WebP exceeds maximum frame count.");
                }
                anmfOffsets.add(payloadStart);
                anmfLengths.add(size);
            }
            long step = chunkSize + (chunkSize & 1L);
            if (payloadStart + step > data.length) break;
            pos = (int) (payloadStart + step);
        }

        if (canvasWidth <= 0 || canvasHeight <= 0 || anmfOffsets.isEmpty()) {
            throw new IOException("No animated WebP frames found.");
        }
        long pixels = (long) canvasWidth * canvasHeight;
        if (pixels > MAX_CANVAS_PIXELS) {
            throw new IOException("Animated WebP dimensions are too large.");
        }

        int[] target =
                ImageProcessor.computeTargetSize(
                        canvasWidth, canvasHeight, MAX_CANVAS_PIXELS, maxDimension);
        int outWidth = target[0];
        int outHeight = target[1];

        Bitmap canvasBitmap =
                Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888);
        canvasBitmap.eraseColor(Color.TRANSPARENT);
        Canvas canvas = new Canvas(canvasBitmap);
        Paint replacePaint = new Paint();
        replacePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC));
        Paint clearPaint = new Paint();
        clearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC));
        clearPaint.setColor(bgColorArgb);

        List<Frame> frames = new ArrayList<>(anmfOffsets.size());
        boolean prevDispose = false;
        Rect prevRect = new Rect();
        boolean completed = false;
        try {
            for (int i = 0; i < anmfOffsets.size(); i++) {
                ImageProcessor.checkCancelled();
                int start = anmfOffsets.get(i);
                int len = anmfLengths.get(i);
                int fx = readLe24(data, start) * 2;
                int fy = readLe24(data, start + 3) * 2;
                int fw = readLe24(data, start + 6) + 1;
                int fh = readLe24(data, start + 9) + 1;
                int durationMs = readLe24(data, start + 12);
                if (durationMs <= 0) durationMs = 100;
                int flags = data[start + 15] & 0xFF;
                boolean disposeToBg = (flags & 0x01) != 0;
                boolean doNotBlend = (flags & 0x02) != 0;

                if (prevDispose) {
                    canvas.drawRect(prevRect, clearPaint);
                }

                byte[] frameWebp = wrapFrameAsStandaloneWebp(data, start + 16, start + len, fw, fh);
                Bitmap frameBitmap = BitmapFactory.decodeByteArray(frameWebp, 0, frameWebp.length);
                if (frameBitmap == null) {
                    throw new IOException("Failed to decode animated WebP frame.");
                }
                try {
                    canvas.drawBitmap(frameBitmap, fx, fy, doNotBlend ? replacePaint : null);
                } finally {
                    frameBitmap.recycle();
                }

                Bitmap snapshot =
                        (outWidth == canvasWidth && outHeight == canvasHeight)
                                ? canvasBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                : Bitmap.createScaledBitmap(
                                        canvasBitmap, outWidth, outHeight, true);
                frames.add(new Frame(snapshot, durationMs));
                prevDispose = disposeToBg;
                prevRect.set(fx, fy, fx + fw, fy + fh);
            }
            completed = true;
            return new Animation(outWidth, outHeight, loopCount, frames);
        } finally {
            canvasBitmap.recycle();
            if (!completed) {
                for (Frame frame : frames) {
                    if (frame.bitmap != null && !frame.bitmap.isRecycled()) {
                        frame.bitmap.recycle();
                    }
                }
            }
        }
    }

    private static byte[] wrapFrameAsStandaloneWebp(
            byte[] data, int subStart, int subEnd, int frameWidth, int frameHeight)
            throws IOException {
        byte[] alphChunk = null;
        byte[] imageChunk = null;
        int pos = subStart;
        while (pos + 8 <= subEnd) {
            String fourCc = fourCc(data, pos);
            long size = readLe32Unsigned(data, pos + 4);
            int payloadStart = pos + 8;
            if (size > subEnd - payloadStart) break;
            if ("ALPH".equals(fourCc)) {
                alphChunk = copyPaddedChunk(data, pos, (int) size);
            } else if ("VP8 ".equals(fourCc) || "VP8L".equals(fourCc)) {
                imageChunk = copyPaddedChunk(data, pos, (int) size);
            }
            long step = size + (size & 1L);
            if (payloadStart + step > subEnd) break;
            pos = (int) (payloadStart + step);
        }
        if (imageChunk == null) {
            throw new IOException("Animated WebP frame missing bitstream.");
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        if (alphChunk != null) {
            byte[] vp8x = new byte[10];
            vp8x[0] = 0x10;
            vp8x[4] = (byte) ((frameWidth - 1) & 0xFF);
            vp8x[5] = (byte) (((frameWidth - 1) >> 8) & 0xFF);
            vp8x[6] = (byte) (((frameWidth - 1) >> 16) & 0xFF);
            vp8x[7] = (byte) ((frameHeight - 1) & 0xFF);
            vp8x[8] = (byte) (((frameHeight - 1) >> 8) & 0xFF);
            vp8x[9] = (byte) (((frameHeight - 1) >> 16) & 0xFF);
            body.write("VP8X".getBytes(StandardCharsets.US_ASCII));
            writeLe32(body, 10);
            body.write(vp8x);
            body.write(alphChunk);
        }
        body.write(imageChunk);
        byte[] content = body.toByteArray();
        ByteArrayOutputStream riff = new ByteArrayOutputStream(12 + content.length);
        riff.write("RIFF".getBytes(StandardCharsets.US_ASCII));
        writeLe32(riff, 4 + content.length);
        riff.write("WEBP".getBytes(StandardCharsets.US_ASCII));
        riff.write(content);
        return riff.toByteArray();
    }

    private static byte[] copyPaddedChunk(byte[] data, int offset, int size) {
        int padded = size + (size & 1);
        byte[] copy = new byte[8 + padded];
        int available = Math.min(8 + size, data.length - offset);
        System.arraycopy(data, offset, copy, 0, available);
        return copy;
    }

    private static boolean isWebpHeader(byte[] data, int len) {
        return len >= 12
                && data[0] == 'R'
                && data[1] == 'I'
                && data[2] == 'F'
                && data[3] == 'F'
                && data[8] == 'W'
                && data[9] == 'E'
                && data[10] == 'B'
                && data[11] == 'P';
    }

    private static byte[] readBounded(File file, int maxBytes) throws IOException {
        int target = (int) Math.min(maxBytes, file.length());
        byte[] buf = new byte[target];
        int read = 0;
        try (FileInputStream stream = new FileInputStream(file)) {
            int n;
            while (read < target && (n = stream.read(buf, read, target - read)) != -1) {
                read += n;
            }
        }
        if (read == target) return buf;
        byte[] trimmed = new byte[read];
        System.arraycopy(buf, 0, trimmed, 0, read);
        return trimmed;
    }

    private static String fourCc(byte[] data, int offset) {
        return new String(data, offset, 4, StandardCharsets.US_ASCII);
    }

    private static int readLe24(byte[] data, int offset) {
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16);
    }

    private static int readLe32Int(byte[] data, int offset) {
        long value = readLe32Unsigned(data, offset);
        return value > Integer.MAX_VALUE ? -1 : (int) value;
    }

    private static long readLe32Unsigned(byte[] data, int offset) {
        return (data[offset] & 0xFFL)
                | ((data[offset + 1] & 0xFFL) << 8)
                | ((data[offset + 2] & 0xFFL) << 16)
                | ((data[offset + 3] & 0xFFL) << 24);
    }

    private static void writeLe32(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 24) & 0xFF);
    }
}
