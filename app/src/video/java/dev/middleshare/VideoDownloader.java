package dev.middleshare;

import android.content.Context;
import android.os.SystemClock;

import com.yausername.youtubedl_android.YoutubeDLRequest;

import java.io.IOException;
import java.util.Locale;

/** Temporary Slice 2 bridge to VideoExtractor until TransferCoordinator replaces VideoTransfers. */
final class VideoDownloader {
    interface Progress {
        void update(String message);
    }

    interface Engine {
        void init(Context context) throws Exception;

        void execute(YoutubeDLRequest request, String id, Progress progress) throws Exception;

        void cancel(String id);
    }

    private final Engine engine;
    private final VideoExtractor.StorageProbe storageProbe;
    private volatile VideoExtractor active;
    private volatile boolean cancelled;

    VideoDownloader() {
        this(null, null);
    }

    VideoDownloader(Engine engine, VideoExtractor.StorageProbe storageProbe) {
        this.engine = engine;
        this.storageProbe = storageProbe;
    }

    void cancel() {
        cancelled = true;
        VideoExtractor extractor = active;
        if (extractor != null) extractor.cancel();
    }

    SharedFile download(
            Context context,
            String url,
            VideoQuality quality,
            String customId,
            boolean needsAudio,
            Progress progress)
            throws IOException {
        VideoExtractor extractor =
                engine == null
                        ? new VideoExtractor(context)
                        : new VideoExtractor(
                                context,
                                new VideoExtractor.Runtime() {
                                    @Override
                                    public void init() throws Exception {
                                        engine.init(context.getApplicationContext());
                                    }

                                    @Override
                                    public void download(
                                            VideoExtractor.DownloadSpec spec,
                                            String processId,
                                            VideoExtractor.ProgressListener listener)
                                            throws Exception {
                                        engine.execute(
                                                VideoExtractor.NativeRuntime.downloadRequest(spec),
                                                processId,
                                                progress::update);
                                    }

                                    @Override
                                    public String inspectFormats(String u, String id) {
                                        throw new UnsupportedOperationException();
                                    }

                                    @Override
                                    public void cancel(String processId) {
                                        engine.cancel(processId);
                                    }
                                },
                                SystemClock::elapsedRealtime,
                                storageProbe,
                                u -> u,
                                250L);
        active = extractor;
        if (cancelled) extractor.cancel();
        return extractor.download(
                url,
                quality,
                customId,
                needsAudio,
                (stage, percent) -> {
                    switch (stage) {
                        case STARTING:
                            progress.update("Starting video tools…");
                            break;
                        case FINDING:
                            progress.update("Finding a downloadable video…");
                            break;
                        case DOWNLOADING:
                            progress.update(
                                    percent >= 0
                                            ? String.format(
                                                    Locale.getDefault(),
                                                    "Downloading video… %d%%",
                                                    percent)
                                            : "Downloading or preparing video…");
                            break;
                    }
                });
    }
}
