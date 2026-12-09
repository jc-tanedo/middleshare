package dev.middleshare;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Retained across configuration changes for local image-batch conversion. */
final class ConversionJob {
    interface Listener {
        void onProgress(int current, int total);

        void onComplete(ConversionJob job);
    }

    final ArrayList<SharedFile> outputs = new ArrayList<>();
    String error;
    boolean completed;
    boolean dispatched;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile boolean cancelled;
    private final java.util.Set<Listener> listeners = new java.util.LinkedHashSet<>();
    private int current = 1;
    private final int total;

    ConversionJob(Context context, List<Uri> inputs, Settings.Format format) {
        this(context, inputs, ImageProcessor.Options.defaults(format));
    }

    ConversionJob(Context context, List<Uri> inputs, ImageProcessor.Options options) {
        Context app = context.getApplicationContext();
        total = inputs.size();
        executor.execute(
                () -> {
                    ArrayList<SharedFile> results = new ArrayList<>();
                    String failure = null;
                    try {
                        MediaCache.cleanExpired(app);
                        for (int i = 0; i < inputs.size(); i++) {
                            ImageProcessor.checkCancelled();
                            if (cancelled) break;
                            int progress = i + 1;
                            main.post(
                                    () -> {
                                        current = progress;
                                        for (Listener observer : new ArrayList<>(listeners))
                                            observer.onProgress(current, total);
                                    });
                            results.add(ImageProcessor.process(app, inputs.get(i), options));
                        }
                    } catch (SecurityException e) {
                        failure =
                                "The sending app did not grant access to this image. Try sharing it"
                                        + " again.";
                    } catch (android.graphics.ImageDecoder.DecodeException e) {
                        failure =
                                "This image could not be decoded. It may be unsupported on this"
                                        + " Android version or damaged.";
                    } catch (IOException e) {
                        failure =
                                e.getMessage() == null
                                        ? "The image could not be read or saved."
                                        : e.getMessage();
                    } catch (RuntimeException | OutOfMemoryError e) {
                        failure =
                                "This share could not be processed safely. Try a smaller file.";
                    }
                    if (failure != null || cancelled) {
                        delete(results);
                        results.clear();
                    }
                    String finalFailure = failure;
                    main.post(
                            () -> {
                                if (cancelled) {
                                    delete(results);
                                    return;
                                }
                                outputs.addAll(results);
                                error = finalFailure;
                                completed = true;
                                deliver();
                            });
                    executor.shutdown();
                });
    }

    void attach(Listener listener) {
        listeners.add(listener);
        listener.onProgress(current, total);
        if (completed) listener.onComplete(this);
    }

    void detach(Listener listener) {
        listeners.remove(listener);
    }

    private void deliver() {
        if (completed)
            for (Listener observer : new ArrayList<>(listeners)) observer.onComplete(this);
    }

    void cancel() {
        cancelled = true;
        executor.shutdownNow();
        if (!dispatched) delete(outputs);
        listeners.clear();
    }

    private static void delete(List<SharedFile> outputs) {
        for (SharedFile output : outputs) output.file.delete();
    }
}
