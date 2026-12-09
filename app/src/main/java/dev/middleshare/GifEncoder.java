package dev.middleshare;

import android.graphics.Color;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Pure Java GIF89a encoder with per-frame median-cut quantization and LZW compression. */
final class GifEncoder {
    static final long MAX_OUTPUT_BYTES = 24L * 1024 * 1024;
    private static final int MAX_PALETTE = 256;
    private static final int TRANSPARENT_INDEX = 255;

    private GifEncoder() {}

    static void encode(AnimatedWebpDecoder.Animation animation, File output) throws IOException {
        if (animation.frames.isEmpty()) throw new IOException("No animation frames to encode.");
        try (BoundedOutput out =
                new BoundedOutput(new BufferedOutputStream(new FileOutputStream(output)))) {
            out.write("GIF89a".getBytes(StandardCharsets.US_ASCII));
            writeLe16(out, animation.width);
            writeLe16(out, animation.height);
            out.write(0x70); // No Global Color Table, 8-bit color resolution.
            out.write(0);
            out.write(0);

            writeLoopExtension(out, animation.loopCount);

            int[] pixels = new int[animation.width * animation.height];
            for (AnimatedWebpDecoder.Frame frame : animation.frames) {
                ImageProcessor.checkCancelled();
                frame.bitmap.getPixels(
                        pixels, 0, animation.width, 0, 0, animation.width, animation.height);
                QuantizedFrame quantized = quantize(pixels);

                int delayCs = Math.max(2, Math.min(65535, Math.round(frame.durationMs / 10.0f)));
                int gcePacked = quantized.hasAlpha ? 0x09 : 0x08;
                out.write(0x21);
                out.write(0xF9);
                out.write(0x04);
                out.write(gcePacked);
                writeLe16(out, delayCs);
                out.write(quantized.hasAlpha ? TRANSPARENT_INDEX : 0);
                out.write(0);

                out.write(0x2C);
                writeLe16(out, 0);
                writeLe16(out, 0);
                writeLe16(out, animation.width);
                writeLe16(out, animation.height);
                out.write(0x87); // Local Color Table present, 256 entries.
                out.write(quantized.palette);

                writeLzwData(out, quantized.indices);
            }
            out.write(0x3B);
            out.flush();
        }
    }

    private static void writeLoopExtension(OutputStream out, int loopCount) throws IOException {
        out.write(0x21);
        out.write(0xFF);
        out.write(0x0B);
        out.write("NETSCAPE2.0".getBytes(StandardCharsets.US_ASCII));
        out.write(0x03);
        out.write(0x01);
        writeLe16(out, Math.max(0, Math.min(65535, loopCount)));
        out.write(0x00);
    }

    private static QuantizedFrame quantize(int[] pixels) {
        int[] hist = new int[32768];
        boolean hasAlpha = false;
        int distinct = 0;
        for (int argb : pixels) {
            if (Color.alpha(argb) < 128) {
                hasAlpha = true;
                continue;
            }
            int key = rgb555(Color.red(argb), Color.green(argb), Color.blue(argb));
            if (hist[key] == 0) distinct++;
            hist[key]++;
        }

        int maxColors = hasAlpha ? TRANSPARENT_INDEX : MAX_PALETTE;
        byte[] palette = new byte[MAX_PALETTE * 3];
        int[] lut = new int[32768];

        if (distinct == 0) {
            byte[] indices = new byte[pixels.length];
            if (hasAlpha) Arrays.fill(indices, (byte) TRANSPARENT_INDEX);
            return new QuantizedFrame(palette, indices, hasAlpha);
        }

        int[] keys = new int[distinct];
        int kIdx = 0;
        for (int k = 0; k < hist.length; k++) {
            if (hist[k] > 0) keys[kIdx++] = k;
        }

        List<Box> boxes = new ArrayList<>(maxColors);
        boxes.add(new Box(keys, 0, keys.length, hist));
        while (boxes.size() < maxColors) {
            int bestIndex = -1;
            int bestScore = 0;
            for (int i = 0; i < boxes.size(); i++) {
                Box box = boxes.get(i);
                if (box.length >= 2 && box.volume > bestScore) {
                    bestScore = box.volume;
                    bestIndex = i;
                }
            }
            if (bestIndex < 0) break;
            Box splitTarget = boxes.remove(bestIndex);
            Box[] halves = splitTarget.split(hist);
            boxes.add(halves[0]);
            boxes.add(halves[1]);
        }

        int paletteCount = boxes.size();
        int[] pr = new int[paletteCount];
        int[] pg = new int[paletteCount];
        int[] pb = new int[paletteCount];
        for (int i = 0; i < paletteCount; i++) {
            int[] avg = boxes.get(i).averageRgb(hist);
            pr[i] = avg[0];
            pg[i] = avg[1];
            pb[i] = avg[2];
            palette[i * 3] = (byte) avg[0];
            palette[i * 3 + 1] = (byte) avg[1];
            palette[i * 3 + 2] = (byte) avg[2];
        }

        Arrays.fill(lut, -1);
        byte[] indices = new byte[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int argb = pixels[i];
            if (Color.alpha(argb) < 128) {
                indices[i] = (byte) TRANSPARENT_INDEX;
                continue;
            }
            int r = Color.red(argb);
            int g = Color.green(argb);
            int b = Color.blue(argb);
            int key = rgb555(r, g, b);
            int mapped = lut[key];
            if (mapped < 0) {
                int qR = (key >> 10) & 0x1F;
                int qG = (key >> 5) & 0x1F;
                int qB = key & 0x1F;
                int cR = (qR << 3) | (qR >> 2);
                int cG = (qG << 3) | (qG >> 2);
                int cB = (qB << 3) | (qB >> 2);
                int best = 0;
                int bestDist = Integer.MAX_VALUE;
                for (int c = 0; c < paletteCount; c++) {
                    int dr = cR - pr[c];
                    int dg = cG - pg[c];
                    int db = cB - pb[c];
                    int dist = dr * dr + dg * dg + db * db;
                    if (dist < bestDist) {
                        bestDist = dist;
                        best = c;
                        if (dist == 0) break;
                    }
                }
                lut[key] = best;
                mapped = best;
            }
            indices[i] = (byte) mapped;
        }
        return new QuantizedFrame(palette, indices, hasAlpha);
    }

    private static int rgb555(int r, int g, int b) {
        return ((r & 0xF8) << 7) | ((g & 0xF8) << 2) | (b >> 3);
    }

    private static final class QuantizedFrame {
        final byte[] palette;
        final byte[] indices;
        final boolean hasAlpha;

        QuantizedFrame(byte[] palette, byte[] indices, boolean hasAlpha) {
            this.palette = palette;
            this.indices = indices;
            this.hasAlpha = hasAlpha;
        }
    }

    private static final class Box {
        final int[] keys;
        final int start;
        final int length;
        final int minR, maxR, minG, maxG, minB, maxB;
        final int volume;

        Box(int[] keys, int start, int length, int[] hist) {
            this.keys = keys;
            this.start = start;
            this.length = length;
            int loR = 31, hiR = 0, loG = 31, hiG = 0, loB = 31, hiB = 0;
            for (int i = start; i < start + length; i++) {
                int k = keys[i];
                int r = (k >> 10) & 0x1F;
                int g = (k >> 5) & 0x1F;
                int b = k & 0x1F;
                if (r < loR) loR = r;
                if (r > hiR) hiR = r;
                if (g < loG) loG = g;
                if (g > hiG) hiG = g;
                if (b < loB) loB = b;
                if (b > hiB) hiB = b;
            }
            this.minR = loR;
            this.maxR = hiR;
            this.minG = loG;
            this.maxG = hiG;
            this.minB = loB;
            this.maxB = hiB;
            this.volume = (hiR - loR + 1) * (hiG - loG + 1) * (hiB - loB + 1);
        }

        Box[] split(int[] hist) {
            int spanR = maxR - minR;
            int spanG = maxG - minG;
            int spanB = maxB - minB;
            final int shift = (spanR >= spanG && spanR >= spanB) ? 10 : (spanG >= spanB ? 5 : 0);

            Integer[] boxed = new Integer[length];
            long totalWeight = 0;
            for (int i = 0; i < length; i++) {
                boxed[i] = keys[start + i];
                totalWeight += hist[boxed[i]];
            }
            Arrays.sort(boxed, Comparator.comparingInt(k -> (k >> shift) & 0x1F));
            for (int i = 0; i < length; i++) keys[start + i] = boxed[i];

            long running = 0;
            int mid = 1;
            for (int i = 0; i < length - 1; i++) {
                running += hist[keys[start + i]];
                if (running * 2 >= totalWeight) {
                    mid = Math.max(1, i + 1);
                    break;
                }
            }
            if (mid >= length) mid = length - 1;
            return new Box[] {
                new Box(keys, start, mid, hist),
                new Box(keys, start + mid, length - mid, hist)
            };
        }

        int[] averageRgb(int[] hist) {
            long sumR = 0, sumG = 0, sumB = 0, total = 0;
            for (int i = start; i < start + length; i++) {
                int k = keys[i];
                int w = hist[k];
                int r5 = (k >> 10) & 0x1F;
                int g5 = (k >> 5) & 0x1F;
                int b5 = k & 0x1F;
                sumR += (long) ((r5 << 3) | (r5 >> 2)) * w;
                sumG += (long) ((g5 << 3) | (g5 >> 2)) * w;
                sumB += (long) ((b5 << 3) | (b5 >> 2)) * w;
                total += w;
            }
            if (total == 0) return new int[] {0, 0, 0};
            return new int[] {
                (int) (sumR / total), (int) (sumG / total), (int) (sumB / total)
            };
        }
    }

    private static void writeLzwData(OutputStream out, byte[] indices) throws IOException {
        final int minCodeSize = 8;
        final int clearCode = 1 << minCodeSize;
        final int eoiCode = clearCode + 1;
        out.write(minCodeSize);

        final int hashSize = 5003;
        int[] hashKeys = new int[hashSize];
        int[] hashCodes = new int[hashSize];
        Arrays.fill(hashKeys, -1);

        byte[] block = new byte[255];
        int blockPos = 0;
        int bitAccum = 0;
        int bitCount = 0;

        int codeSize = minCodeSize + 1;
        int nextCode = eoiCode + 1;
        int maxCode = 1 << codeSize;

        // Emit Clear Code initially.
        bitAccum |= (clearCode << bitCount);
        bitCount += codeSize;
        while (bitCount >= 8) {
            block[blockPos++] = (byte) (bitAccum & 0xFF);
            bitAccum >>= 8;
            bitCount -= 8;
            if (blockPos == 255) {
                out.write(255);
                out.write(block, 0, 255);
                blockPos = 0;
            }
        }

        int prefix = indices[0] & 0xFF;
        for (int i = 1; i < indices.length; i++) {
            int suffix = indices[i] & 0xFF;
            int key = (prefix << 8) | suffix;
            int slot = (key % hashSize + hashSize) % hashSize;
            int step = slot == 0 ? 1 : hashSize - slot;
            int found = -1;
            while (hashKeys[slot] != -1) {
                if (hashKeys[slot] == key) {
                    found = hashCodes[slot];
                    break;
                }
                slot -= step;
                if (slot < 0) slot += hashSize;
            }
            if (found >= 0) {
                prefix = found;
            } else {
                bitAccum |= (prefix << bitCount);
                bitCount += codeSize;
                while (bitCount >= 8) {
                    block[blockPos++] = (byte) (bitAccum & 0xFF);
                    bitAccum >>= 8;
                    bitCount -= 8;
                    if (blockPos == 255) {
                        out.write(255);
                        out.write(block, 0, 255);
                        blockPos = 0;
                    }
                }
                if (nextCode < 4096) {
                    if (nextCode == maxCode && codeSize < 12) {
                        codeSize++;
                        maxCode = 1 << codeSize;
                    }
                    hashKeys[slot] = key;
                    hashCodes[slot] = nextCode++;
                } else {
                    bitAccum |= (clearCode << bitCount);
                    bitCount += codeSize;
                    while (bitCount >= 8) {
                        block[blockPos++] = (byte) (bitAccum & 0xFF);
                        bitAccum >>= 8;
                        bitCount -= 8;
                        if (blockPos == 255) {
                            out.write(255);
                            out.write(block, 0, 255);
                            blockPos = 0;
                        }
                    }
                    Arrays.fill(hashKeys, -1);
                    nextCode = eoiCode + 1;
                    codeSize = minCodeSize + 1;
                    maxCode = 1 << codeSize;
                }
                prefix = suffix;
            }
        }

        // Emit final prefix, bumping codeSize afterward if the decoder expects a wider EOI.
        int[] trailing = new int[] {prefix, eoiCode};
        for (int idx = 0; idx < trailing.length; idx++) {
            bitAccum |= (trailing[idx] << bitCount);
            bitCount += codeSize;
            while (bitCount >= 8) {
                block[blockPos++] = (byte) (bitAccum & 0xFF);
                bitAccum >>= 8;
                bitCount -= 8;
                if (blockPos == 255) {
                    out.write(255);
                    out.write(block, 0, 255);
                    blockPos = 0;
                }
            }
            if (idx == 0 && nextCode == maxCode && codeSize < 12) {
                codeSize++;
            }
        }
        if (bitCount > 0) {
            block[blockPos++] = (byte) (bitAccum & 0xFF);
        }
        if (blockPos > 0) {
            out.write(blockPos);
            out.write(block, 0, blockPos);
        }
        out.write(0x00);
    }

    private static void writeLe16(OutputStream out, int value) throws IOException {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
    }

    private static final class BoundedOutput extends FilterOutputStream {
        private long written;

        BoundedOutput(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int b) throws IOException {
            checkLimit(1);
            out.write(b);
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            checkLimit(len);
            out.write(b, off, len);
        }

        private void checkLimit(int count) throws IOException {
            written += count;
            if (written > MAX_OUTPUT_BYTES) {
                throw new IOException("Encoded GIF exceeds the 24 MB output limit.");
            }
        }
    }
}
