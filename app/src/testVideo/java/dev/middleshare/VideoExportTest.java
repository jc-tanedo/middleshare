package dev.middleshare;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;

public class VideoExportTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void fittingUneditedMp4KeepsOriginalBytes() throws Exception {
        File input = temp.newFile("original.mp4");
        Files.write(input.toPath(), new byte[] {1, 2, 3});
        File output = new File(temp.getRoot(), "result.mp4");
        VideoExport.write(
                () -> {
                    throw new AssertionError("Encoder started on passthrough");
                },
                input,
                output,
                true,
                4000,
                0,
                4000,
                false,
                1);
        assertArrayEquals(Files.readAllBytes(input.toPath()), Files.readAllBytes(output.toPath()));
    }

    @Test
    public void fitsTrimmedClipAndOmitsMutedAudio() throws Exception {
        String ffmpeg = System.getenv("MIDDLESHARE_TEST_FFMPEG");
        org.junit.Assume.assumeTrue(ffmpeg != null);
        File source = new File(temp.getRoot(), "source.mp4");
        Process generate =
                new ProcessBuilder(
                                ffmpeg,
                                "-loglevel",
                                "error",
                                "-f",
                                "lavfi",
                                "-i",
                                "testsrc2=size=640x360:rate=30",
                                "-f",
                                "lavfi",
                                "-i",
                                "sine=frequency=440",
                                "-t",
                                "5",
                                "-c:v",
                                "libx264",
                                "-crf",
                                "0",
                                "-c:a",
                                "aac",
                                source.getPath())
                        .inheritIO()
                        .start();
        assertEquals(0, generate.waitFor());
        assertTrue(source.length() > 1048576);
        for (boolean mute : new boolean[] {true, false}) {
            File output = new File(temp.getRoot(), "clip-" + mute + ".mp4");
            VideoExport.write(
                    () -> new ProcessBuilder(ffmpeg),
                    source,
                    output,
                    true,
                    5000,
                    1000,
                    3000,
                    mute,
                    1);
            assertTrue(output.length() > 0 && output.length() <= 1048576);
            Process probe =
                    new ProcessBuilder(ffmpeg, "-i", output.getPath(), "-f", "null", "-")
                            .redirectErrorStream(true)
                            .start();
            String report = new String(probe.getInputStream().readAllBytes());
            assertEquals(0, probe.waitFor());
            assertTrue(report, report.contains("Duration: 00:00:02.00"));
            assertEquals(report, !mute, report.contains("Audio:"));
        }
    }
}
