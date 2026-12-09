package dev.middleshare;

import static org.junit.Assert.*;

import android.content.Context;

import com.yausername.youtubedl_android.YoutubeDLRequest;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class VideoExtractorTest {
    private Context context;
    private AtomicLong clockMs;
    private long allocatableBytes;
    private VideoExtractor.RedirectResolver noOpRedirects;

    @Before
    public void setup() {
        context = RuntimeEnvironment.getApplication();
        clockMs = new AtomicLong(1_000L);
        allocatableBytes = 2L * 1024 * 1024 * 1024;
        noOpRedirects = url -> url;
    }

    private VideoExtractor extractor(VideoExtractor.Runtime runtime) {
        return new VideoExtractor(
                context, runtime, clockMs::get, path -> allocatableBytes, noOpRedirects, 10L);
    }

    @Test
    public void nativeRequestBuildersEnforceSafetyAndQualityFlags() throws Exception {
        File work = Files.createTempDirectory(context.getCacheDir().toPath(), "req-").toFile();
        try {
            for (VideoQuality quality : VideoQuality.values()) {
                YoutubeDLRequest request =
                        VideoExtractor.NativeRuntime.downloadRequest(
                                new VideoExtractor.DownloadSpec(
                                        "https://example.com/v", work, quality, "137", true));
                if (quality == VideoQuality.BEST) {
                    assertFalse(request.hasOption("-f"));
                    assertFalse(request.hasOption("-S"));
                } else {
                    assertEquals(quality.selector("137", true), request.getOption("-f"));
                }
                assertEquals(quality.sort(), request.getOption("-S"));
                assertEquals(
                        String.valueOf(VideoExtractor.MAX_VIDEO_BYTES),
                        request.getOption("--max-filesize"));
                assertTrue(request.hasOption("--ignore-config"));
                assertTrue(request.hasOption("--no-playlist"));
                assertEquals("1", request.getOption("--playlist-items"));
                if (quality.isAudioOnly()) {
                    assertTrue(request.hasOption("-x"));
                    assertEquals("m4a", request.getOption("--audio-format"));
                    assertEquals("0", request.getOption("--audio-quality"));
                    assertFalse(request.hasOption("--merge-output-format"));
                } else {
                    assertEquals("mp4/mkv", request.getOption("--merge-output-format"));
                }
                assertFalse(request.hasOption("--recode-video"));
                assertFalse(request.hasOption("--no-check-certificates"));
            }

            YoutubeDLRequest inspect =
                    VideoExtractor.NativeRuntime.formatsRequest("https://example.com/v");
            assertTrue(inspect.hasOption("--skip-download"));
            assertTrue(inspect.hasOption("--dump-single-json"));
            assertTrue(inspect.hasOption("--ignore-config"));
            assertTrue(inspect.hasOption("--no-playlist"));
            assertFalse(inspect.hasOption("-o"));
        } finally {
            MediaCache.deleteTree(work);
        }
    }

    @Test
    public void downloadAppliesRedirectResolverAndEmitsStructuredProgress() throws Exception {
        List<String> urlsSeen = new ArrayList<>();
        List<Integer> percents = new ArrayList<>();
        VideoExtractor extractor =
                new VideoExtractor(
                        context,
                        new VideoExtractor.Runtime() {
                            public void init() {}

                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String processId,
                                    VideoExtractor.ProgressListener progress)
                                    throws Exception {
                                urlsSeen.add(spec.url);
                                progress.onProgress(VideoExtractor.Stage.DOWNLOADING, 42);
                                Files.write(
                                        new File(spec.workDir, "video.mp4").toPath(),
                                        new byte[] {0, 1, 2, 3});
                                progress.onProgress(VideoExtractor.Stage.DOWNLOADING, 100);
                            }

                            public String inspectFormats(String url, String processId) {
                                throw new AssertionError();
                            }

                            public void cancel(String processId) {}
                        },
                        clockMs::get,
                        path -> allocatableBytes,
                        url -> "https://www.facebook.com/reel/777888999/",
                        10L);

        SharedFile out =
                extractor.download(
                        "https://m.facebook.com/share/r/abc/?mibextid=1",
                        VideoQuality.BEST,
                        null,
                        false,
                        (stage, percent) -> {
                            if (stage == VideoExtractor.Stage.DOWNLOADING) percents.add(percent);
                        });
        assertEquals(List.of("https://www.facebook.com/reel/777888999/"), urlsSeen);
        assertEquals(List.of(42, 100), percents);
        assertEquals("video/mp4", out.mime);
        assertTrue(out.file.isFile());

        SharedFile audio =
                extractor(
                                new VideoExtractor.Runtime() {
                                    public void init() {}

                                    public void download(
                                            VideoExtractor.DownloadSpec spec,
                                            String processId,
                                            VideoExtractor.ProgressListener progress)
                                            throws Exception {
                                        Files.write(
                                                new File(spec.workDir, "video.m4a").toPath(),
                                                new byte[] {9, 8, 7, 6});
                                    }

                                    public String inspectFormats(String url, String processId) {
                                        throw new AssertionError();
                                    }

                                    public void cancel(String processId) {}
                                })
                        .download(
                                "https://example.com/music",
                                VideoQuality.AUDIO,
                                null,
                                false,
                                (stage, percent) -> {});
        assertEquals("audio/mp4", audio.mime);
        assertTrue(audio.file.getName().endsWith(".m4a"));
        assertTrue(audio.file.isFile());
    }

    @Test
    public void downloadTimeoutAndWorkQuotaTriggerViaWatchdogWithoutRealSleeping() {
        CountDownLatch timeoutCancelled = new CountDownLatch(1);
        VideoExtractor timeoutExtractor =
                extractor(
                        new VideoExtractor.Runtime() {
                            public void init() {}

                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p)
                                    throws Exception {
                                clockMs.addAndGet(VideoExtractor.MAX_DURATION_MS + 1);
                                assertTrue(timeoutCancelled.await(2, TimeUnit.SECONDS));
                            }

                            public String inspectFormats(String url, String id) {
                                return null;
                            }

                            public void cancel(String id) {
                                timeoutCancelled.countDown();
                            }
                        });
        IOException timeout =
                assertThrows(
                        IOException.class,
                        () ->
                                timeoutExtractor.download(
                                        "https://example.com/v",
                                        VideoQuality.BEST,
                                        null,
                                        false,
                                        (s, pct) -> {}));
        assertTrue(timeout.getMessage().contains("10 minute"));

        CountDownLatch quotaCancelled = new CountDownLatch(1);
        VideoExtractor quotaExtractor =
                extractor(
                        new VideoExtractor.Runtime() {
                            public void init() {}

                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p)
                                    throws Exception {
                                File bloated = new File(spec.workDir, "video.part");
                                try (RandomAccessFile raf = new RandomAccessFile(bloated, "rw")) {
                                    raf.setLength(VideoExtractor.MAX_WORK_BYTES + 1);
                                }
                                assertTrue(quotaCancelled.await(2, TimeUnit.SECONDS));
                            }

                            public String inspectFormats(String url, String id) {
                                return null;
                            }

                            public void cancel(String id) {
                                quotaCancelled.countDown();
                            }
                        });
        IOException quota =
                assertThrows(
                        IOException.class,
                        () ->
                                quotaExtractor.download(
                                        "https://example.com/v",
                                        VideoQuality.BEST,
                                        null,
                                        false,
                                        (s, pct) -> {}));
        assertTrue(quota.getMessage().contains("temporary storage limit"));
    }

    @Test
    public void formatLookupTimeoutAndSpecificFacebookErrorsArePreserved() {
        CountDownLatch lookupCancelled = new CountDownLatch(1);
        VideoExtractor timedOut =
                extractor(
                        new VideoExtractor.Runtime() {
                            public void init() {}

                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p) {}

                            public String inspectFormats(String url, String id) throws Exception {
                                clockMs.addAndGet(VideoExtractor.FORMAT_TIMEOUT_MS + 1);
                                assertTrue(lookupCancelled.await(2, TimeUnit.SECONDS));
                                return VideoFormatsTest.METADATA;
                            }

                            public void cancel(String id) {
                                lookupCancelled.countDown();
                            }
                        });
        IOException timeoutErr =
                assertThrows(
                        IOException.class, () -> timedOut.formats("https://example.com/v"));
        assertTrue(timeoutErr.getMessage().contains("timed out"));

        VideoExtractor ageGated =
                extractor(
                        new VideoExtractor.Runtime() {
                            public void init() {}

                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p) {}

                            public String inspectFormats(String url, String id) throws Exception {
                                throw new Exception(
                                        "ERROR: [facebook] 123: This video is age-restricted and requires authentication");
                            }

                            public void cancel(String id) {}
                        });
        IOException ageErr =
                assertThrows(
                        IOException.class,
                        () -> ageGated.formats("https://www.facebook.com/reel/123"));
        assertTrue(ageErr.getMessage().contains("age-restricted"));
        assertFalse(ageErr.getMessage().contains("ERROR: [facebook]"));

        VideoExtractor loginWall =
                extractor(
                        new VideoExtractor.Runtime() {
                            public void init() {}

                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p) {}

                            public String inspectFormats(String url, String id) throws Exception {
                                throw new Exception(
                                        "ERROR: [facebook] 123: No video found. Check if this post is accessible in your browser without being logged-in.");
                            }

                            public void cancel(String id) {}
                        });
        IOException loginErr =
                assertThrows(
                        IOException.class,
                        () -> loginWall.formats("https://www.facebook.com/reel/123"));
        assertTrue(loginErr.getMessage().contains("requires signing in or is private"));
        assertFalse(loginErr.getMessage().contains("ERROR: [facebook]"));
    }

    @Test
    public void insufficientStorageStopsBeforeInitAndUnknownErrorsStaySanitized() {
        allocatableBytes = 100L * 1024 * 1024;
        VideoExtractor noSpace =
                extractor(
                        new VideoExtractor.Runtime() {
                            public void init() {
                                fail("Started runtime without enough storage");
                            }

                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p) {}

                            public String inspectFormats(String url, String id) {
                                return null;
                            }

                            public void cancel(String id) {}
                        });
        IOException spaceErr =
                assertThrows(
                        IOException.class,
                        () ->
                                noSpace.download(
                                        "https://example.com/v",
                                        VideoQuality.BEST,
                                        null,
                                        false,
                                        (s, pct) -> {}));
        assertTrue(spaceErr.getMessage().contains("512 MB"));

        allocatableBytes = 2L * 1024 * 1024 * 1024;
        VideoExtractor broken =
                extractor(
                        new VideoExtractor.Runtime() {
                            public void init() {}

                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p)
                                    throws Exception {
                                throw new Exception("secret stderr token=xyz");
                            }

                            public String inspectFormats(String url, String id) {
                                return null;
                            }

                            public void cancel(String id) {}
                        });
        IOException sanitized =
                assertThrows(
                        IOException.class,
                        () ->
                                broken.download(
                                        "https://example.com/v",
                                        VideoQuality.BEST,
                                        null,
                                        false,
                                        (s, pct) -> {}));
        assertFalse(sanitized.getMessage().contains("secret stderr"));
    }

    @Test
    public void cancellationAndLinkageErrorsAreHandledConsistently() {
        VideoExtractor cancelled =
                extractor(
                        new VideoExtractor.Runtime() {
                            public void init() {
                                fail("Initialized after cancel");
                            }

                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p) {}

                            public String inspectFormats(String url, String id) {
                                return null;
                            }

                            public void cancel(String id) {}
                        });
        cancelled.cancel();
        assertThrows(
                InterruptedIOException.class,
                () ->
                        cancelled.download(
                                "https://example.com/v",
                                VideoQuality.BEST,
                                null,
                                false,
                                (s, pct) -> {}));
        assertThrows(
                InterruptedIOException.class, () -> cancelled.formats("https://example.com/v"));

        LinkageError linkage = new NoClassDefFoundError("missing");
        VideoExtractor missingLib =
                extractor(
                        new VideoExtractor.Runtime() {
                            public void init() {
                                throw linkage;
                            }

                            public void download(
                                    VideoExtractor.DownloadSpec spec,
                                    String id,
                                    VideoExtractor.ProgressListener p) {}

                            public String inspectFormats(String url, String id) {
                                return null;
                            }

                            public void cancel(String id) {}
                        });
        IOException dlErr =
                assertThrows(
                        IOException.class,
                        () ->
                                missingLib.download(
                                        "https://example.com/v",
                                        VideoQuality.BEST,
                                        null,
                                        false,
                                        (s, pct) -> {}));
        IOException fmtErr =
                assertThrows(IOException.class, () -> missingLib.formats("https://example.com/v"));
        assertSame(linkage, dlErr.getCause());
        assertSame(linkage, fmtErr.getCause());
        assertTrue(fmtErr.getMessage().contains("Video tools could not run"));
    }
}
