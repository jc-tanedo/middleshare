package dev.middleshare;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;

final class ImageProcessor {
    static final long MAX_INPUT_BYTES = 64L * 1024 * 1024;
    static final long MAX_SOURCE_PIXELS = 256_000_000L;
    static final long CACHE_LIFETIME_MS = MediaCache.CACHE_LIFETIME_MS;

    private static final java.util.Set<String> HEIF_AVIF_BRANDS =
            java.util.Set.of(
                    "heic", "heix", "hevc", "hevx", "mif1", "msf1", "heim", "heis", "hevm",
                    "hevs", "avif", "avis");

    static final class Options {
        final Settings.Format format;
        final Settings.ImageQuality quality;
        final boolean stripMetadata;
        final boolean preserveAnimatedWebp;

        Options(
                Settings.Format format,
                Settings.ImageQuality quality,
                boolean stripMetadata) {
            this(format, quality, stripMetadata, true);
        }

        Options(
                Settings.Format format,
                Settings.ImageQuality quality,
                boolean stripMetadata,
                boolean preserveAnimatedWebp) {
            this.format = format;
            this.quality = quality;
            this.stripMetadata = stripMetadata;
            this.preserveAnimatedWebp = preserveAnimatedWebp;
        }

        static Options defaults(Settings.Format format) {
            return new Options(format, Settings.ImageQuality.HIGH, false, true);
        }

        static Options fromSettings(Context context) {
            return new Options(
                    Settings.getFormat(context),
                    Settings.getImageQuality(context),
                    Settings.isStripMetadata(context),
                    Settings.isPreserveAnimatedWebp(context));
        }
    }

    static SharedFile process(Context context, Uri source, Settings.Format format)
            throws IOException {
        return process(context, source, Options.defaults(format));
    }

    static SharedFile process(Context context, Uri source, Options options) throws IOException {
        if (source == null || !"content".equals(source.getScheme())) {
            throw new IOException(
                    "Share an image file from another app. Image links are not supported yet.");
        }
        File input = File.createTempFile("incoming-", ".tmp", context.getCacheDir());
        File output = null;
        boolean complete = false;
        try {
            try (InputStream stream = context.getContentResolver().openInputStream(source);
                    FileOutputStream sink = new FileOutputStream(input)) {
                if (stream == null)
                    throw new IOException("The sending app did not provide a readable image.");
                byte[] buffer = new byte[64 * 1024];
                long bytes = 0;
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    checkCancelled();
                    bytes += count;
                    if (bytes > MAX_INPUT_BYTES)
                        throw new IOException("This image exceeds the 64 MB input limit.");
                    sink.write(buffer, 0, count);
                }
            }
            checkCancelled();
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(input.getPath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outMimeType == null) {
                throw new IOException("This file is not a supported image, or it is damaged.");
            }
            boolean webp = isWebp(input);
            SharedFile staged = null;
            if (webp && options.preserveAnimatedWebp && AnimatedWebpDecoder.isAnimatedWebp(input)) {
                staged = tryConvertAnimatedWebp(context, input, options);
                if (staged != null) output = staged.file;
            }
            if (staged == null) {
                boolean convertible = webp || isHeifOrAvif(input);
                boolean isGif = "image/gif".equals(bounds.outMimeType);
                boolean isJpeg = "image/jpeg".equals(bounds.outMimeType);
                boolean exceedsMaxDim =
                        options.quality.maxDimension > 0
                                && Math.max(bounds.outWidth, bounds.outHeight)
                                        > options.quality.maxDimension;
                boolean reencode =
                        convertible
                                || (!isGif
                                        && (options.stripMetadata
                                                || exceedsMaxDim
                                                || (isJpeg
                                                        && options.quality
                                                                != Settings.ImageQuality.HIGH)));

                if (reencode) {
                    Settings.Format targetFormat =
                            convertible
                                    ? options.format
                                    : (isJpeg ? Settings.Format.JPEG : Settings.Format.PNG);
                    output = MediaCache.newOutputFile(context, targetFormat.extension);
                    convert(input, output, targetFormat, options.quality);
                    staged = new SharedFile(context, output, targetFormat.mime);
                } else {
                    String mime = bounds.outMimeType;
                    String extension = MediaCache.extensionForImageMime(mime);
                    staged = MediaCache.stageFile(context, input, extension, mime);
                    output = staged.file;
                }
            }
            checkCancelled();
            complete = true;
            return staged;
        } finally {
            input.delete();
            if (!complete && output != null) output.delete();
        }
    }

    private static SharedFile tryConvertAnimatedWebp(
            Context context, File input, Options options) throws IOException {
        int maxDim = AnimatedWebpDecoder.MAX_GIF_DIMENSION;
        if (options.quality == Settings.ImageQuality.COMPACT) maxDim = 480;
        File gifOutput = null;
        AnimatedWebpDecoder.Animation animation = null;
        try {
            animation = AnimatedWebpDecoder.decode(input, maxDim);
            if (animation.frames.size() < 2) return null;
            gifOutput = MediaCache.newOutputFile(context, ".gif");
            GifEncoder.encode(animation, gifOutput);
            if (!gifOutput.isFile()
                    || gifOutput.length() == 0
                    || gifOutput.length() > GifEncoder.MAX_OUTPUT_BYTES) {
                gifOutput.delete();
                return null;
            }
            return new SharedFile(context, gifOutput, "image/gif");
        } catch (InterruptedIOException cancelled) {
            if (gifOutput != null) gifOutput.delete();
            throw cancelled;
        } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
            if (gifOutput != null) gifOutput.delete();
            return null;
        } finally {
            if (animation != null) animation.recycle();
        }
    }

    static boolean isWebp(File input) throws IOException {
        byte[] header = new byte[12];
        try (FileInputStream stream = new FileInputStream(input)) {
            if (stream.read(header) != header.length) return false;
        }
        return header[0] == 'R'
                && header[1] == 'I'
                && header[2] == 'F'
                && header[3] == 'F'
                && header[8] == 'W'
                && header[9] == 'E'
                && header[10] == 'B'
                && header[11] == 'P';
    }

    static boolean isHeifOrAvif(File input) throws IOException {
        byte[] header = new byte[64];
        int read = 0;
        try (FileInputStream stream = new FileInputStream(input)) {
            int count;
            while (read < header.length
                    && (count = stream.read(header, read, header.length - read)) != -1) {
                read += count;
            }
        }
        if (read < 12
                || header[4] != 'f'
                || header[5] != 't'
                || header[6] != 'y'
                || header[7] != 'p') {
            return false;
        }
        long boxSize =
                ((header[0] & 0xFFL) << 24)
                        | ((header[1] & 0xFFL) << 16)
                        | ((header[2] & 0xFFL) << 8)
                        | (header[3] & 0xFFL);
        if (boxSize > 0 && boxSize < 12) return false;
        int limit = boxSize == 0 ? read : (int) Math.min(read, boxSize);
        if (isHeifOrAvifBrand(header, 8)) return true;
        for (int offset = 16; offset + 4 <= limit; offset += 4) {
            if (isHeifOrAvifBrand(header, offset)) return true;
        }
        return false;
    }

    private static boolean isHeifOrAvifBrand(byte[] header, int offset) {
        if (offset + 4 > header.length) return false;
        String brand =
                new String(
                        header, offset, 4, java.nio.charset.StandardCharsets.US_ASCII);
        return HEIF_AVIF_BRANDS.contains(brand);
    }

    static int[] computeTargetSize(int width, int height, long maxPixels, int maxDimension)
            throws IOException {
        if (width <= 0 || height <= 0) {
            throw new IOException("This file is not a supported image, or it is damaged.");
        }
        long pixels = (long) width * height;
        if (pixels > MAX_SOURCE_PIXELS) {
            throw new IOException(
                    "This image is too large to convert safely. Try a smaller image or free some"
                            + " memory.");
        }
        int targetW = width;
        int targetH = height;
        if (maxDimension > 0 && Math.max(width, height) > maxDimension) {
            if (width >= height) {
                targetW = maxDimension;
                targetH = Math.max(1, (int) Math.round((double) height * maxDimension / width));
            } else {
                targetH = maxDimension;
                targetW = Math.max(1, (int) Math.round((double) width * maxDimension / height));
            }
        }
        long targetPixels = (long) targetW * targetH;
        if (targetPixels > maxPixels) {
            double scale = Math.sqrt((double) maxPixels / targetPixels);
            targetW = Math.max(1, (int) Math.floor(targetW * scale));
            targetH = Math.max(1, (int) Math.floor(targetH * scale));
        }
        return new int[] {targetW, targetH};
    }

    private static void convert(
            File input, File output, Settings.Format format, Settings.ImageQuality quality)
            throws IOException {
        Bitmap decoded = null;
        Bitmap flattened = null;
        try {
            decoded =
                    ImageDecoder.decodeBitmap(
                            ImageDecoder.createSource(input),
                            (decoder, info, source) -> {
                                // Budget for decoding plus a second bitmap when flattening JPEG
                                // transparency.
                                long budget =
                                        Math.min(
                                                16_000_000L, Runtime.getRuntime().maxMemory() / 16);
                                int srcWidth = info.getSize().getWidth();
                                int srcHeight = info.getSize().getHeight();
                                try {
                                    int[] target =
                                            computeTargetSize(
                                                    srcWidth,
                                                    srcHeight,
                                                    budget,
                                                    quality.maxDimension);
                                    if (target[0] != srcWidth || target[1] != srcHeight) {
                                        decoder.setTargetSize(target[0], target[1]);
                                    }
                                } catch (IOException tooLarge) {
                                    throw new ImageTooLargeException();
                                }
                                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                                decoder.setTargetColorSpace(
                                        android.graphics.ColorSpace.get(
                                                android.graphics.ColorSpace.Named.SRGB));
                            });
            checkCancelled();
            Bitmap result = decoded;
            if (format == Settings.Format.JPEG && decoded.hasAlpha()) {
                flattened =
                        Bitmap.createBitmap(
                                decoded.getWidth(), decoded.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(flattened);
                canvas.drawColor(Color.WHITE);
                canvas.drawBitmap(decoded, 0, 0, null);
                result = flattened;
            }
            try (FileOutputStream stream = new FileOutputStream(output)) {
                Bitmap.CompressFormat codec =
                        format == Settings.Format.JPEG
                                ? Bitmap.CompressFormat.JPEG
                                : Bitmap.CompressFormat.PNG;
                if (!result.compress(codec, quality.jpegQuality, stream))
                    throw new IOException("Image encoding failed.");
            }
        } catch (ImageTooLargeException | OutOfMemoryError e) {
            throw new IOException(
                    "This image is too large to convert safely. Try a smaller image or free some"
                            + " memory.");
        } finally {
            if (flattened != null) flattened.recycle();
            if (decoded != null) decoded.recycle();
        }
    }

    static void checkCancelled() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted())
            throw new InterruptedIOException("Conversion cancelled.");
    }

    static void cleanExpired(Context context) {
        MediaCache.cleanExpired(context);
    }

    private static final class ImageTooLargeException extends RuntimeException {}
}
