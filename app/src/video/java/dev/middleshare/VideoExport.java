package dev.middleshare;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Writes one complete shareable file. All times are milliseconds. */
final class VideoExport {
    static final int MAX_MIB = 256;

    interface Encoder {
        ProcessBuilder open() throws IOException;
    }

    static void write(
            Encoder factory,
            File input,
            File output,
            boolean mp4,
            long duration,
            long start,
            long end,
            boolean mute,
            int limitMiB)
            throws IOException {
        if (limitMiB < 1 || limitMiB > MAX_MIB || end > duration || start < 0 || end <= start) {
            throw new IOException("Choose a valid time range and a size from 1 to 256 MiB.");
        }
        long bytes = limitMiB * 1048576L;
        if (mp4 && start == 0 && end == duration && !mute && input.length() <= bytes) {
            Files.copy(input.toPath(), output.toPath());
            return;
        }
        long rate = (bytes - 8192) * 7200 / (end - start) - (mute ? 0 : 96000);
        if (rate < 64000) throw new IOException("Shorten the clip or choose a larger size.");
        int edge = rate < 400000 ? 480 : rate < 1500000 ? 854 : 1920;
        ProcessBuilder encoder = factory.open();
        List<String> args = new ArrayList<>(encoder.command());
        args.addAll(
                List.of(
                        "-nostdin",
                        "-v",
                        "error",
                        "-protocol_whitelist",
                        "file",
                        "-format_whitelist",
                        "mov,matroska,webm,avi,mpegts,ogg,flv,mpeg",
                        "-ss",
                        seconds(start),
                        "-i",
                        input.getPath(),
                        "-t",
                        seconds(end - start),
                        "-map",
                        "0:V:0",
                        "-map_metadata",
                        "-1",
                        "-map_chapters",
                        "-1",
                        "-vf",
                        "scale=w='min(iw,"
                                + edge
                                + ")':h='min(ih,"
                                + edge
                                + ")':force_original_aspect_ratio=decrease:force_divisible_by=2,setsar=1",
                        "-c:v",
                        "libx264",
                        "-threads",
                        "2",
                        "-preset",
                        "veryfast",
                        "-pix_fmt",
                        "yuv420p",
                        "-b:v",
                        Long.toString(Math.min(rate, 8000000))));
        if (mute) args.add("-an");
        else args.addAll(List.of("-map", "0:a:0?", "-c:a", "aac", "-b:a", "96k", "-ac", "2"));
        args.addAll(List.of("-movflags", "+faststart", output.getPath()));
        Process process =
                encoder.command(args)
                        .redirectErrorStream(true)
                        .redirectOutput(new File("/dev/null"))
                        .start();
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(10);
        try {
            while (!process.waitFor(250, TimeUnit.MILLISECONDS)) {
                if (System.nanoTime() >= deadline)
                    throw new IOException("Export timed out. Try a shorter clip.");
                if (output.length() > bytes)
                    throw new IOException(
                            "Clip exceeds the target. Shorten it or increase the size.");
            }
            if (process.exitValue() != 0 || output.length() == 0)
                throw new IOException("This video could not be converted to MP4.");
            if (output.length() > bytes)
                throw new IOException("Clip exceeds the target. Shorten it or increase the size.");
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Export cancelled.");
        } finally {
            process.destroyForcibly();
        }
    }

    private static String seconds(long millis) {
        return java.math.BigDecimal.valueOf(millis, 3).toPlainString();
    }
}
