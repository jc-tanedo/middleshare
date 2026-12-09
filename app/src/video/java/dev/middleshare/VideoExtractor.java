package dev.middleshare;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.storage.StorageManager;

import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Supervises video extraction and format lookup behind a domain-level runtime seam.
 */
final class VideoExtractor {
    static final long MAX_VIDEO_BYTES = 256L * 1024 * 1024;
    static final long MAX_WORK_BYTES = 3 * MAX_VIDEO_BYTES;
    static final long MAX_DURATION_MS = 10 * 60 * 1000L;
    static final long FORMAT_TIMEOUT_MS = 60_000L;
    private static final long DEFAULT_WATCHDOG_MS = 250L;

    private static final String RUNTIME_FAILURE =
            "Video tools could not run. Reinstall the matching MiddleShare Video APK for your"
                    + " device, then try again.";

    enum Stage {
        STARTING,
        FINDING,
        DOWNLOADING
    }

    interface ProgressListener {
        void onProgress(Stage stage, int percent);
    }

    static final class DownloadSpec {
        final String url;
        final File workDir;
        final VideoQuality quality;
        final String customFormatId;
        final boolean needsAudio;

        DownloadSpec(
                String url,
                File workDir,
                VideoQuality quality,
                String customFormatId,
                boolean needsAudio) {
            this.url = url;
            this.workDir = workDir;
            this.quality = quality;
            this.customFormatId = customFormatId;
            this.needsAudio = needsAudio;
        }
    }

    interface Runtime {
        void init() throws Exception;

        void download(DownloadSpec spec, String processId, ProgressListener progress)
                throws Exception;

        String inspectFormats(String url, String processId) throws Exception;

        void cancel(String processId);
    }

    interface Clock {
        long elapsedRealtimeMs();
    }

    interface StorageProbe {
        long allocatableBytes(File path) throws IOException;
    }

    interface RedirectResolver {
        String resolve(String url);
    }

    interface FormatLookupListener {
        void ready(FormatLookup lookup);
    }

    static final class NativeRuntime implements Runtime {
        private final Context app;

        NativeRuntime(Context context) {
            this.app = context.getApplicationContext();
        }

        private static YoutubeDLRequest baseRequest(String url) {
            YoutubeDLRequest request = new YoutubeDLRequest(url);
            request.addOption("--ignore-config");
            request.addOption("--no-playlist");
            request.addOption("--playlist-items", "1");
            request.addOption("--no-cache-dir");
            request.addOption("--socket-timeout", 20);
            request.addOption("--extractor-retries", 1);
            return request;
        }

        static YoutubeDLRequest downloadRequest(DownloadSpec spec) {
            YoutubeDLRequest request = baseRequest(spec.url);
            request.addOption("--no-mtime");
            request.addOption("--no-write-thumbnail");
            request.addOption("--no-write-info-json");
            request.addOption("--retries", 2);
            request.addOption("--fragment-retries", 2);
            request.addOption("--concurrent-fragments", 2);
            request.addOption("--max-filesize", MAX_VIDEO_BYTES);
            request.addOption("--match-filter", "!is_live & !is_upcoming");
            if (spec.quality != VideoQuality.BEST) {
                request.addOption("-f", spec.quality.selector(spec.customFormatId, spec.needsAudio));
                if (spec.quality.sort() != null) request.addOption("-S", spec.quality.sort());
            }
            if (spec.quality.isAudioOnly()) {
                request.addOption("-x");
                request.addOption("--audio-format", "m4a");
                request.addOption("--audio-quality", "0");
            } else {
                request.addOption("--merge-output-format", "mp4/mkv");
            }
            request.addOption("-o", new File(spec.workDir, "video.%(ext)s").getAbsolutePath());
            return request;
        }

        static YoutubeDLRequest formatsRequest(String url) {
            YoutubeDLRequest request = baseRequest(url);
            request.addOption("--skip-download");
            request.addOption("--dump-single-json");
            request.addOption("--no-warnings");
            request.addOption("--retries", 1);
            return request;
        }

        @Override
        public void init() throws Exception {
            synchronized (NativeRuntime.class) {
                YoutubeDL.getInstance().init(app);
                BundledYtDlp.install(app);
                FFmpeg.getInstance().init(app);
            }
        }

        @Override
        public void download(DownloadSpec spec, String processId, ProgressListener progress)
                throws Exception {
            YoutubeDL.getInstance()
                    .execute(
                            downloadRequest(spec),
                            processId,
                            (percent, eta, line) -> {
                                int normalized =
                                        percent >= 0 && percent <= 100
                                                ? Math.round(percent)
                                                : -1;
                                progress.onProgress(Stage.DOWNLOADING, normalized);
                                return kotlin.Unit.INSTANCE;
                            });
        }

        @Override
        public String inspectFormats(String url, String processId) throws Exception {
            return YoutubeDL.getInstance()
                    .execute(formatsRequest(url), processId, null)
                    .getOut();
        }

        @Override
        public void cancel(String processId) {
            YoutubeDL.getInstance().destroyProcessById(processId);
        }
    }

    static final class FormatLookup {
        interface Loader {
            List<VideoFormat> load() throws IOException;
        }

        List<VideoFormat> formats;
        String error;
        boolean completed;
        private boolean cancelled;
        private FormatLookupListener listener;
        private final Runnable stop;
        private final ExecutorService ownedExecutor;

        FormatLookup(
                Loader loader, Runnable stop, Executor worker, Executor main) {
            this.stop = stop;
            this.ownedExecutor = worker == null ? Executors.newSingleThreadExecutor() : null;
            Executor targetWorker = worker != null ? worker : ownedExecutor;
            targetWorker.execute(
                    () -> {
                        List<VideoFormat> loaded = null;
                        String failed = null;
                        try {
                            loaded = loader.load();
                        } catch (IOException e) {
                            failed =
                                    e.getMessage() == null
                                            ? "Couldn’t load formats. Select Custom to retry, or"
                                                    + " use a preset."
                                            : e.getMessage();
                        } catch (RuntimeException | OutOfMemoryError e) {
                            failed =
                                    "Couldn’t load formats. Select Custom to retry, or use a"
                                            + " preset.";
                        }
                        List<VideoFormat> finalFormats = loaded;
                        String finalError = failed;
                        main.execute(
                                () -> {
                                    if (cancelled) return;
                                    formats = finalFormats;
                                    error = finalError;
                                    completed = true;
                                    deliver();
                                });
                        if (ownedExecutor != null) ownedExecutor.shutdown();
                    });
        }

        void attach(FormatLookupListener listener) {
            this.listener = listener;
            deliver();
        }

        void detach() {
            listener = null;
        }

        private void deliver() {
            if (completed && listener != null) listener.ready(this);
        }

        void cancel() {
            cancelled = true;
            detach();
            stop.run();
            if (ownedExecutor != null) ownedExecutor.shutdownNow();
        }
    }

    private interface SupervisedOperation<T> {
        T run(String resolvedUrl, String processId, AtomicReference<String> stopped)
                throws Exception;
    }

    private final Context app;
    private final Runtime runtime;
    private final Clock clock;
    private final StorageProbe storage;
    private final RedirectResolver redirects;
    private final long watchdogPeriodMs;
    private final AtomicBoolean cancelled = new AtomicBoolean();

    VideoExtractor(Context context) {
        this(
                context,
                new NativeRuntime(context),
                SystemClock::elapsedRealtime,
                defaultStorageProbe(context),
                new FacebookRedirectResolver(),
                DEFAULT_WATCHDOG_MS);
    }

    VideoExtractor(
            Context context,
            Runtime runtime,
            Clock clock,
            StorageProbe storage,
            RedirectResolver redirects,
            long watchdogPeriodMs) {
        this.app = context.getApplicationContext();
        this.runtime = runtime;
        this.clock = clock;
        this.storage = storage;
        this.redirects = redirects;
        this.watchdogPeriodMs = watchdogPeriodMs;
    }

    private static StorageProbe defaultStorageProbe(Context context) {
        Context app = context.getApplicationContext();
        return path -> {
            StorageManager manager = app.getSystemService(StorageManager.class);
            return manager.getAllocatableBytes(manager.getUuidForPath(path));
        };
    }

    void cancel() {
        cancelled.set(true);
    }

    FormatLookup startFormatLookup(String rawUrl) {
        Handler main = new Handler(Looper.getMainLooper());
        return new FormatLookup(() -> formats(rawUrl), this::cancel, null, main::post);
    }

    SharedFile download(
            String rawUrl,
            VideoQuality quality,
            String customFormatId,
            boolean needsAudio,
            ProgressListener progress)
            throws IOException {
        File work = new File(app.getCacheDir(), "video-" + UUID.randomUUID());
        if (!work.mkdirs()) throw new IOException("Cannot create temporary video storage.");
        try {
            return runSupervised(
                    rawUrl,
                    work,
                    MAX_DURATION_MS,
                    "This download exceeded the 10 minute limit.",
                    false,
                    (resolvedUrl, processId, stopped) -> {
                        if (storage.allocatableBytes(work) < 2 * MAX_VIDEO_BYTES) {
                            throw new DomainException(
                                    "Free at least 512 MB of storage before downloading a video.");
                        }
                        progress.onProgress(Stage.STARTING, -1);
                        runtime.init();
                        checkCancelled(false);
                        progress.onProgress(Stage.FINDING, -1);
                        runtime.download(
                                new DownloadSpec(
                                        resolvedUrl, work, quality, customFormatId, needsAudio),
                                processId,
                                progress);
                        checkCancelled(false);
                        if (stopped.get() != null) throw new DomainException(stopped.get());
                        SharedFile output = prepareOutput(app, work);
                        if (cancelled.get()
                                || Thread.currentThread().isInterrupted()
                                || stopped.get() != null) {
                            output.file.delete();
                            checkCancelled(false);
                            throw new DomainException(stopped.get());
                        }
                        return output;
                    });
        } finally {
            MediaCache.deleteTree(work);
        }
    }

    List<VideoFormat> formats(String rawUrl) throws IOException {
        return runSupervised(
                rawUrl,
                null,
                FORMAT_TIMEOUT_MS,
                "Format lookup timed out. Try a preset or retry Custom.",
                true,
                (resolvedUrl, processId, stopped) -> {
                    runtime.init();
                    checkCancelled(true);
                    String json = runtime.inspectFormats(resolvedUrl, processId);
                    checkCancelled(true);
                    if (stopped.get() != null) throw new DomainException(stopped.get());
                    return VideoFormat.parse(json);
                });
    }

    private <T> T runSupervised(
            String rawUrl,
            File workDir,
            long timeoutMs,
            String timeoutMessage,
            boolean forFormats,
            SupervisedOperation<T> operation)
            throws IOException {
        String processId = UUID.randomUUID().toString();
        AtomicReference<String> stopped = new AtomicReference<>();
        ScheduledExecutorService monitor = Executors.newSingleThreadScheduledExecutor();
        long started = clock.elapsedRealtimeMs();
        try {
            checkCancelled(forFormats);
            String resolvedUrl = redirects.resolve(rawUrl);
            checkCancelled(forFormats);
            monitor.scheduleWithFixedDelay(
                    () -> {
                        if (cancelled.get()) {
                            stopped.compareAndSet(
                                    null,
                                    forFormats ? "Format lookup cancelled." : "Download cancelled.");
                        }
                        if (clock.elapsedRealtimeMs() - started > timeoutMs) {
                            stopped.compareAndSet(null, timeoutMessage);
                        }
                        if (workDir != null && MediaCache.size(workDir) > MAX_WORK_BYTES) {
                            stopped.compareAndSet(
                                    null, "This video exceeds the temporary storage limit.");
                        }
                        if (stopped.get() != null) stopProcess(processId);
                    },
                    0,
                    watchdogPeriodMs,
                    TimeUnit.MILLISECONDS);
            T result = operation.run(resolvedUrl, processId, stopped);
            if (stopped.get() != null) throw new DomainException(stopped.get());
            return result;
        } catch (DomainException e) {
            checkCancelled(forFormats);
            if (stopped.get() != null) throw new IOException(stopped.get());
            throw new IOException(e.getMessage(), e.getCause());
        } catch (InterruptedIOException e) {
            throw e;
        } catch (LinkageError e) {
            checkCancelled(forFormats);
            throw new IOException(RUNTIME_FAILURE, e);
        } catch (Exception e) {
            checkCancelled(forFormats);
            if (stopped.get() != null) throw new IOException(stopped.get());
            if (e instanceof IOException && isCuratedDomainIo(e.getMessage())) throw (IOException) e;
            throw new IOException(classifyError(e, forFormats));
        } finally {
            if (cancelled.get() || stopped.get() != null) stopProcess(processId);
            monitor.shutdownNow();
        }
    }

    static SharedFile prepareOutput(Context context, File work) throws IOException {
        File[] files =
                work.listFiles(
                        (dir, name) ->
                                name.startsWith("video.")
                                        && MediaCache.mimeForDownload(name) != null);
        if (files == null || files.length != 1)
            throw new DomainException(
                    "No single video was produced. This link may not contain a supported video, or"
                            + " the video exceeds the size limit.");
        File file = files[0];
        if (!file.isFile() || file.length() == 0 || file.length() > MAX_VIDEO_BYTES)
            throw new DomainException("The downloaded video is empty or exceeds the 256 MB limit.");
        String extension = "." + MediaCache.extensionOf(file.getName());
        String mime = MediaCache.mimeForDownload(file.getName());
        return MediaCache.stageFile(context, file, extension, mime);
    }

    private void stopProcess(String processId) {
        try {
            runtime.cancel(processId);
        } catch (RuntimeException | LinkageError ignored) {
            /* Retry on the next monitor tick. */
        }
    }

    private void checkCancelled(boolean forFormats) throws InterruptedIOException {
        if (cancelled.get() || Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException(
                    forFormats ? "Format lookup cancelled." : "Download cancelled.");
        }
    }

    private static String classifyError(Throwable error, boolean forFormats) {
        StringBuilder details = new StringBuilder();
        Throwable current = error;
        while (current != null) {
            if (current.getMessage() != null) {
                details.append(current.getMessage().toLowerCase(Locale.ROOT)).append('\n');
            }
            current = current.getCause();
        }
        String text = details.toString();
        if (text.contains("is_live")
                || text.contains("is_upcoming")
                || text.contains("live event")
                || text.contains("live stream")
                || text.contains("premieres in")) {
            return "Live and upcoming videos are not supported.";
        }
        if (text.contains("age-restricted")
                || text.contains("age_restricted")
                || text.contains("confirm your age")
                || text.contains("inappropriate for some users")) {
            return "This video is age-restricted and requires signing in, which MiddleShare does"
                    + " not support.";
        }
        if (text.contains("requires authentication")
                || text.contains("without being logged-in")
                || text.contains("private video")
                || text.contains("members-only")
                || text.contains("cookies")
                || text.contains("log in")
                || text.contains("login")
                || text.contains("http error 401")
                || text.contains("http error 403")) {
            return "This video requires signing in or is private. MiddleShare only downloads"
                    + " public links without an account.";
        }
        if (text.contains("max-filesize") || text.contains("larger than max")) {
            return "The downloaded video is empty or exceeds the 256 MB limit.";
        }
        return forFormats
                ? "Couldn’t load formats. Check your connection, try a preset, or select Custom to"
                        + " retry."
                : "No downloadable video was found. This link may be unsupported, require a"
                        + " sign-in, or be unavailable. Check your connection and try again.";
    }

    private static boolean isCuratedDomainIo(String message) {
        if (message == null) return false;
        return message.startsWith("Format information is too large")
                || message.startsWith("Live and upcoming")
                || message.startsWith("No selectable video formats")
                || message.startsWith("Couldn’t read video formats")
                || message.startsWith("The bundled video extractor failed")
                || message.startsWith("Cannot prepare")
                || message.startsWith("Unsupported cached file");
    }

    private static final class DomainException extends IOException {
        DomainException(String message) {
            super(message);
        }
    }
}
