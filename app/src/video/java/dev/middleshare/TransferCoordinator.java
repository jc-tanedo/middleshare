package dev.middleshare;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Owns video Transfer lifecycle, persistence, recovery, throttling, and handoff/discard rules.
 * No source URLs or Activity references are persisted.
 */
final class TransferCoordinator {
    static final int MAX_PENDING_TRANSFERS = 20;
    static final int MAX_ACTIVE_TRANSFERS = 5;
    private static final long NOTIFICATION_THROTTLE_MS = 1_000L;

    interface Observer {
        void onChanged(TransferSnapshot snapshot);
    }

    interface ExtractorFactory {
        VideoExtractor create();
    }

    interface Clock {
        long elapsedRealtimeMs();
    }

    interface WallClock {
        long currentTimeMillis();
    }

    interface NotificationSink {
        void publish(TransferSnapshot snapshot);

        void cancel(int notificationId);
    }

    private static final class Record {
        final String id;
        final int notificationId;
        final ComponentName destination;
        final VideoExtractor extractor;
        final VideoQuality quality;
        // Source URL/host and lookup parameters live strictly in memory for retry; never persisted.
        final String sourceUrl;
        final String sourceHost;
        final String customFormatId;
        final boolean needsAudio;
        final boolean editBeforeShare;
        TransferSnapshot.State state;
        int progressPercent;
        String statusText;
        String error;
        List<SharedFile> outputs;
        long lastNotificationElapsedMs = Long.MIN_VALUE / 2;

        Record(
                String id,
                int notificationId,
                ComponentName destination,
                VideoExtractor extractor,
                VideoQuality quality,
                String sourceUrl,
                String sourceHost,
                String customFormatId,
                boolean needsAudio,
                boolean editBeforeShare,
                TransferSnapshot.State state,
                int progressPercent,
                String statusText,
                String error,
                List<SharedFile> outputs) {
            this.id = id;
            this.notificationId = notificationId;
            this.destination = destination;
            this.extractor = extractor;
            this.quality = quality == null ? VideoQuality.BEST : quality;
            this.sourceUrl = sourceUrl;
            this.sourceHost = sourceHost;
            this.customFormatId = customFormatId;
            this.needsAudio = needsAudio;
            this.editBeforeShare = editBeforeShare;
            this.state = state;
            this.progressPercent = progressPercent;
            this.statusText = statusText;
            this.error = error;
            this.outputs = outputs == null ? Collections.emptyList() : outputs;
        }

        TransferSnapshot snapshot() {
            boolean retryable = state == TransferSnapshot.State.FAILED && sourceUrl != null;
            return new TransferSnapshot(
                    id,
                    notificationId,
                    state,
                    progressPercent,
                    statusText,
                    error,
                    destination,
                    outputs,
                    sourceHost,
                    retryable,
                    editBeforeShare);
        }
    }

    private static TransferCoordinator sharedInstance;

    static synchronized TransferCoordinator shared(Context context) {
        if (sharedInstance == null) {
            Context app = context.getApplicationContext();
            Handler main = new Handler(Looper.getMainLooper());
            sharedInstance =
                    new TransferCoordinator(
                            app,
                            new File(app.getNoBackupFilesDir(), "video-transfers"),
                            () -> new VideoExtractor(app),
                            SystemClock::elapsedRealtime,
                            System::currentTimeMillis,
                            Executors.newSingleThreadExecutor(),
                            main::post,
                            androidNotificationSink(app));
        }
        return sharedInstance;
    }

    static synchronized void setSharedForTests(TransferCoordinator coordinator) {
        sharedInstance = coordinator;
    }

    static synchronized void resetSharedForTests() {
        sharedInstance = null;
    }

    static NotificationSink androidNotificationSink(Context context) {
        Context app = context.getApplicationContext();
        return new NotificationSink() {
            @Override
            public void publish(TransferSnapshot snapshot) {
                VideoNotifications.publish(app, snapshot);
            }

            @Override
            public void cancel(int notificationId) {
                NotificationManager manager = app.getSystemService(NotificationManager.class);
                if (manager != null) manager.cancel(notificationId);
            }
        };
    }

    private final Context app;
    private final File storeDir;
    private final ExtractorFactory extractorFactory;
    private final Clock clock;
    private final WallClock wallClock;
    private final Executor workerExecutor;
    private final Executor mainExecutor;
    private final NotificationSink notifications;
    private final Map<String, Record> records = new LinkedHashMap<>();
    private final ArrayDeque<Record> queue = new ArrayDeque<>();
    private Record activeRecord;
    private final Set<Observer> observers = new LinkedHashSet<>();

    TransferCoordinator(
            Context context,
            File storeDir,
            ExtractorFactory extractorFactory,
            Clock clock,
            WallClock wallClock,
            Executor workerExecutor,
            Executor mainExecutor,
            NotificationSink notifications) {
        this.app = context.getApplicationContext();
        this.storeDir = storeDir;
        this.extractorFactory = extractorFactory;
        this.clock = clock;
        this.wallClock = wallClock;
        this.workerExecutor = workerExecutor;
        this.mainExecutor = mainExecutor;
        this.notifications = notifications;
    }

    TransferSnapshot start(
            String url,
            VideoQuality quality,
            String customFormatId,
            boolean needsAudio,
            ComponentName destination)
            throws IOException {
        return start(url, quality, customFormatId, needsAudio, destination, false);
    }

    TransferSnapshot start(
            String url,
            VideoQuality quality,
            String customFormatId,
            boolean needsAudio,
            ComponentName destination,
            boolean editBeforeShare)
            throws IOException {
        recover();
        Record created;
        TransferSnapshot initialSnapshot;
        boolean startImmediately;
        synchronized (this) {
            long pending =
                    records.values().stream()
                            .filter(
                                    r ->
                                            r.state == TransferSnapshot.State.READY
                                                    || r.state == TransferSnapshot.State.FAILED)
                            .count();
            if (pending >= MAX_PENDING_TRANSFERS)
                throw new IOException(app.getString(R.string.transfer_pending_limit));
            long activeCount =
                    records.values().stream()
                            .filter(
                                    r ->
                                            r.state == TransferSnapshot.State.RUNNING
                                                    || r.state == TransferSnapshot.State.QUEUED)
                            .count();
            if (activeCount >= MAX_ACTIVE_TRANSFERS) {
                throw new IOException(app.getString(R.string.transfer_queue_limit));
            }
            String id = UUID.randomUUID().toString();
            int notifId = notificationId(id);
            VideoExtractor extractor = extractorFactory.create();
            startImmediately = activeRecord == null;
            created =
                    new Record(
                            id,
                            notifId,
                            destination,
                            extractor,
                            quality,
                            url,
                            Settings.videoHost(url),
                            customFormatId,
                            needsAudio,
                            editBeforeShare,
                            startImmediately
                                    ? TransferSnapshot.State.RUNNING
                                    : TransferSnapshot.State.QUEUED,
                            -1,
                            app.getString(
                                    startImmediately
                                            ? R.string.transfer_starting
                                            : R.string.transfer_queued),
                            null,
                            Collections.emptyList());
            persist(created);
            records.put(id, created);
            if (startImmediately) {
                activeRecord = created;
            } else {
                queue.addLast(created);
            }
            initialSnapshot = created.snapshot();
        }
        emitChanged(initialSnapshot);
        if (!startImmediately) {
            notifications.publish(initialSnapshot);
        } else {
            workerExecutor.execute(() -> runExtraction(created));
        }
        synchronized (this) {
            return created.snapshot();
        }
    }

    private void runExtraction(Record record) {
        List<SharedFile> outputs = Collections.emptyList();
        String failure = null;
        try {
            MediaCache.cleanExpired(app, wallClock.currentTimeMillis());
            SharedFile result =
                    record.extractor.download(
                            record.sourceUrl,
                            record.quality,
                            record.customFormatId,
                            record.needsAudio,
                            (stage, percent) -> handleProgress(record, stage, percent));
            outputs = Collections.singletonList(result);
        } catch (IOException e) {
            failure =
                    e.getMessage() == null
                            ? "The video could not be downloaded."
                            : e.getMessage();
        } catch (RuntimeException | OutOfMemoryError e) {
            failure = "This share could not be processed safely. Try a different link.";
        }

        List<SharedFile> finalOutputs = outputs;
        String finalFailure = failure;
        mainExecutor.execute(() -> finishExtraction(record, finalOutputs, finalFailure));
    }

    private void handleProgress(Record record, VideoExtractor.Stage stage, int percent) {
        boolean audio = record.quality.isAudioOnly();
        String text;
        switch (stage) {
            case STARTING:
                text = app.getString(R.string.transfer_starting);
                break;
            case FINDING:
                text = audio ? "Finding audio…" : "Finding a downloadable video…";
                break;
            case DOWNLOADING:
                if (percent >= 0) {
                    text =
                            String.format(
                                    Locale.getDefault(),
                                    audio ? "Downloading audio… %d%%" : "Downloading video… %d%%",
                                    percent);
                } else {
                    text =
                            audio
                                    ? "Downloading or preparing audio…"
                                    : "Downloading or preparing video…";
                }
                break;
            default:
                text = app.getString(R.string.transfer_starting);
                break;
        }
        mainExecutor.execute(
                () -> {
                    TransferSnapshot snapshot;
                    boolean publishNotification = false;
                    synchronized (this) {
                        if (record.state != TransferSnapshot.State.RUNNING) return;
                        record.progressPercent = percent;
                        record.statusText = text;
                        snapshot = record.snapshot();
                        long now = clock.elapsedRealtimeMs();
                        if (now - record.lastNotificationElapsedMs >= NOTIFICATION_THROTTLE_MS) {
                            record.lastNotificationElapsedMs = now;
                            publishNotification = true;
                        }
                    }
                    emitChanged(snapshot);
                    if (publishNotification) notifications.publish(snapshot);
                });
    }

    private void finishExtraction(Record record, List<SharedFile> outputs, String failure) {
        TransferSnapshot snapshot;
        Record promoted = null;
        TransferSnapshot promotedSnapshot = null;
        synchronized (this) {
            if (record.state != TransferSnapshot.State.RUNNING) {
                deleteOutputs(outputs);
                return;
            }
            if (failure != null) {
                deleteOutputs(outputs);
                record.outputs = Collections.emptyList();
                record.error = failure;
                record.state = TransferSnapshot.State.FAILED;
                record.statusText = app.getString(R.string.transfer_failed);
            } else {
                record.outputs = outputs;
                record.error = null;
                record.progressPercent = 100;
                record.state = TransferSnapshot.State.READY;
                record.statusText = app.getString(R.string.transfer_ready);
            }
            saveQuietly(record);
            snapshot = record.snapshot();
            if (record == activeRecord) {
                activeRecord = null;
                promoted = promoteNextLocked();
                if (promoted != null) promotedSnapshot = promoted.snapshot();
            }
        }
        emitChanged(snapshot);
        notifications.publish(snapshot);
        if (promoted != null) {
            emitChanged(promotedSnapshot);
            notifications.publish(promotedSnapshot);
            Record nextToRun = promoted;
            workerExecutor.execute(() -> runExtraction(nextToRun));
        }
    }

    private Record promoteNextLocked() {
        while (!queue.isEmpty()) {
            Record next = queue.pollFirst();
            if (next != null && next.state == TransferSnapshot.State.QUEUED) {
                next.state = TransferSnapshot.State.RUNNING;
                next.progressPercent = -1;
                next.statusText = app.getString(R.string.transfer_starting);
                activeRecord = next;
                return next;
            }
        }
        return null;
    }

    TransferSnapshot activeTransfer() {
        synchronized (this) {
            return activeRecord == null ? null : activeRecord.snapshot();
        }
    }

    TransferSnapshot find(String id) {
        if (!validId(id)) return null;
        synchronized (this) {
            Record existing = records.get(id);
            if (existing != null) {
                return existing.state == TransferSnapshot.State.REMOVED
                        ? null
                        : existing.snapshot();
            }
            Record loaded = loadFromDisk(id);
            if (loaded == null) return null;
            records.put(id, loaded);
            return loaded.snapshot();
        }
    }

    List<TransferSnapshot> recover() {
        List<TransferSnapshot> recovered = new ArrayList<>();
        List<Record> toExpire = new ArrayList<>();
        synchronized (this) {
            File[] files =
                    ensureStoreDir()
                            .listFiles(
                                    (dir, name) ->
                                            name.endsWith(".json") || name.endsWith(".json.bak"));
            Set<String> seen = new LinkedHashSet<>();
            long now = wallClock.currentTimeMillis();
            if (files != null) {
                for (File file : files) {
                    long savedAt = file.lastModified();
                    String id = file.getName().substring(0, file.getName().indexOf(".json"));
                    if (!seen.add(id)) continue;
                    TransferSnapshot found = find(id);
                    if (found == null) continue;
                    Record record = records.get(id);
                    if (record != null
                            && record.state != TransferSnapshot.State.RUNNING
                            && record.state != TransferSnapshot.State.QUEUED
                            && now - savedAt > MediaCache.CACHE_LIFETIME_MS) {
                        toExpire.add(record);
                    } else {
                        recovered.add(found);
                    }
                }
            }
        }
        for (Record expired : toExpire) {
            discard(expired.id);
        }
        return recovered;
    }

    void interrupt(String id, String message) {
        if (!validId(id)) return;
        TransferSnapshot snapshot;
        VideoExtractor extractorToCancel = null;
        Record promoted = null;
        TransferSnapshot promotedSnapshot = null;
        synchronized (this) {
            Record record = records.get(id);
            if (record == null
                    || (record.state != TransferSnapshot.State.RUNNING
                            && record.state != TransferSnapshot.State.QUEUED)) {
                return;
            }
            extractorToCancel = record.extractor;
            queue.remove(record);
            deleteOutputs(record.outputs);
            record.outputs = Collections.emptyList();
            record.error = message;
            record.state = TransferSnapshot.State.FAILED;
            record.statusText = app.getString(R.string.transfer_failed);
            saveQuietly(record);
            snapshot = record.snapshot();
            if (record == activeRecord) {
                activeRecord = null;
                promoted = promoteNextLocked();
                if (promoted != null) promotedSnapshot = promoted.snapshot();
            }
        }
        if (extractorToCancel != null) extractorToCancel.cancel();
        emitChanged(snapshot);
        notifications.publish(snapshot);
        if (promoted != null) {
            emitChanged(promotedSnapshot);
            notifications.publish(promotedSnapshot);
            Record nextToRun = promoted;
            workerExecutor.execute(() -> runExtraction(nextToRun));
        }
    }

    void interruptActive(String message) {
        List<TransferSnapshot> interruptedSnapshots = new ArrayList<>();
        List<VideoExtractor> extractors = new ArrayList<>();
        synchronized (this) {
            List<Record> active = new ArrayList<>();
            if (activeRecord != null && activeRecord.state == TransferSnapshot.State.RUNNING) {
                active.add(activeRecord);
            }
            activeRecord = null;
            while (!queue.isEmpty()) {
                Record queued = queue.pollFirst();
                if (queued != null && queued.state == TransferSnapshot.State.QUEUED) {
                    active.add(queued);
                }
            }
            for (Record record : active) {
                if (record.extractor != null) extractors.add(record.extractor);
                deleteOutputs(record.outputs);
                record.outputs = Collections.emptyList();
                record.error = message;
                record.state = TransferSnapshot.State.FAILED;
                record.statusText = app.getString(R.string.transfer_failed);
                saveQuietly(record);
                interruptedSnapshots.add(record.snapshot());
            }
        }
        for (VideoExtractor extractor : extractors) extractor.cancel();
        for (TransferSnapshot snapshot : interruptedSnapshots) {
            emitChanged(snapshot);
            notifications.publish(snapshot);
        }
    }

    void markHandedOff(String id) {
        removeInternal(id, true);
    }

    void discard(String id) {
        removeInternal(id, false);
    }

    String sourceUrlFor(String id) {
        if (!validId(id)) return null;
        synchronized (this) {
            Record record = records.get(id);
            return record == null ? null : record.sourceUrl;
        }
    }

    TransferSnapshot retry(String id) throws IOException {
        if (!validId(id)) throw new IOException(app.getString(R.string.transfer_missing));
        String url;
        VideoQuality quality;
        String customFormatId;
        boolean needsAudio;
        boolean editBeforeShare;
        ComponentName destination;
        synchronized (this) {
            Record failed = records.get(id);
            if (failed == null
                    || failed.state != TransferSnapshot.State.FAILED
                    || failed.sourceUrl == null) {
                throw new IOException(app.getString(R.string.transfer_interrupted));
            }
            long activeCount =
                    records.values().stream()
                            .filter(
                                    r ->
                                            !id.equals(r.id)
                                                    && (r.state == TransferSnapshot.State.RUNNING
                                                            || r.state
                                                                    == TransferSnapshot.State.QUEUED))
                            .count();
            if (activeCount >= MAX_ACTIVE_TRANSFERS) {
                throw new IOException(app.getString(R.string.transfer_queue_limit));
            }
            url = failed.sourceUrl;
            quality = failed.quality;
            customFormatId = failed.customFormatId;
            needsAudio = failed.needsAudio;
            editBeforeShare = failed.editBeforeShare;
            destination = failed.destination;
        }
        discard(id);
        return start(url, quality, customFormatId, needsAudio, destination, editBeforeShare);
    }

    private void removeInternal(String id, boolean keepOutputFiles) {
        if (!validId(id)) return;
        TransferSnapshot removedSnapshot = null;
        VideoExtractor extractorToCancel = null;
        Record promoted = null;
        TransferSnapshot promotedSnapshot = null;
        int notifId = notificationId(id);
        synchronized (this) {
            Record record = records.get(id);
            if (record == null) {
                record = loadFromDisk(id);
            }
            if (record != null) {
                if (record.state == TransferSnapshot.State.REMOVED) return;
                extractorToCancel = record.extractor;
                queue.remove(record);
                if (!keepOutputFiles) {
                    deleteOutputs(record.outputs);
                }
                record.state = TransferSnapshot.State.REMOVED;
                record.outputs = Collections.emptyList();
                records.remove(id);
                notifId = record.notificationId;
                removedSnapshot = record.snapshot();
                if (record == activeRecord) {
                    activeRecord = null;
                    promoted = promoteNextLocked();
                    if (promoted != null) promotedSnapshot = promoted.snapshot();
                }
            }
            new AtomicFile(metadataFile(id)).delete();
        }
        if (extractorToCancel != null) extractorToCancel.cancel();
        notifications.cancel(notifId);
        if (removedSnapshot != null) emitChanged(removedSnapshot);
        if (promoted != null) {
            emitChanged(promotedSnapshot);
            notifications.publish(promotedSnapshot);
            Record nextToRun = promoted;
            workerExecutor.execute(() -> runExtraction(nextToRun));
        }
    }

    void repostReadyNotification(String id) {
        TransferSnapshot snapshot = find(id);
        if (snapshot != null && snapshot.completed()) {
            notifications.publish(snapshot);
        }
    }

    void observe(Observer observer) {
        synchronized (this) {
            observers.add(observer);
        }
    }

    void forget(Observer observer) {
        synchronized (this) {
            observers.remove(observer);
        }
    }

    private void emitChanged(TransferSnapshot snapshot) {
        List<Observer> copy;
        synchronized (this) {
            copy = new ArrayList<>(observers);
        }
        for (Observer observer : copy) observer.onChanged(snapshot);
    }

    private File ensureStoreDir() {
        if (!storeDir.isDirectory()) storeDir.mkdirs();
        return storeDir;
    }

    private File metadataFile(String id) {
        return new File(ensureStoreDir(), id + ".json");
    }

    private void persist(Record record) throws IOException {
        AtomicFile file = new AtomicFile(metadataFile(record.id));
        FileOutputStream stream = null;
        try {
            JSONObject data =
                    new JSONObject()
                            .put("id", record.id)
                            .put("notification", record.notificationId)
                            .put("editBeforeShare", record.editBeforeShare)
                            .put(
                                    "complete",
                                    record.state != TransferSnapshot.State.RUNNING
                                            && record.state != TransferSnapshot.State.QUEUED)
                            .put(
                                    "favorite",
                                    record.destination == null
                                            ? JSONObject.NULL
                                            : record.destination.flattenToString())
                            .put("error", record.error == null ? JSONObject.NULL : record.error);
            JSONArray files = new JSONArray();
            for (SharedFile output : record.outputs) files.put(output.file.getName());
            data.put("files", files);
            stream = file.startWrite();
            stream.write(data.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(stream);
        } catch (Exception error) {
            if (stream != null) file.failWrite(stream);
            throw new IOException("Cannot save download state.", error);
        }
    }

    private void saveQuietly(Record record) {
        try {
            persist(record);
        } catch (IOException ignored) {
            record.statusText = app.getString(R.string.transfer_state_warning);
        }
    }

    private Record loadFromDisk(String id) {
        File file = new File(ensureStoreDir(), id + ".json");
        if (!file.isFile() && !new File(file.getPath() + ".bak").isFile()) return null;
        try {
            JSONObject data =
                    new JSONObject(
                            new String(
                                    new AtomicFile(file).readFully(), StandardCharsets.UTF_8));
            if (!id.equals(data.getString("id"))) return null;
            int notifId = data.getInt("notification");
            // Ignore legacy advance selections; only the explicit favorite shortcut persists a
            // target.
            String target = data.isNull("favorite") ? null : data.getString("favorite");
            ComponentName destination =
                    target == null ? null : ComponentName.unflattenFromString(target);
            String error = data.isNull("error") ? null : data.getString("error");
            if (!data.getBoolean("complete")) {
                error = app.getString(R.string.transfer_interrupted);
            }
            List<SharedFile> outputs = new ArrayList<>();
            JSONArray files = data.getJSONArray("files");
            for (int i = 0; i < files.length(); i++) {
                String name = files.getString(i);
                if (!MediaCache.isCachedFileName(name))
                    throw new IOException("Invalid cached file");
                File output = new File(MediaCache.sharedDirectory(app), name);
                String mime = MediaCache.mimeForDownload(name);
                if (!output.isFile() || mime == null) {
                    error = app.getString(R.string.transfer_missing);
                } else {
                    outputs.add(new SharedFile(app, output, mime));
                }
            }
            if (error == null && outputs.isEmpty()) {
                error = app.getString(R.string.transfer_missing);
            }
            TransferSnapshot.State state =
                    error == null
                            ? TransferSnapshot.State.READY
                            : TransferSnapshot.State.FAILED;
            String status =
                    app.getString(
                            error == null ? R.string.transfer_ready : R.string.transfer_failed);
            return new Record(
                    id,
                    notifId,
                    destination,
                    null,
                    VideoQuality.BEST,
                    null,
                    null,
                    null,
                    false,
                    data.optBoolean("editBeforeShare"),
                    state,
                    error == null ? 100 : -1,
                    status,
                    error,
                    outputs);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean validId(String id) {
        return id != null && id.matches("[a-f0-9-]{36}");
    }

    private static int notificationId(String id) {
        return 2000 + (id.hashCode() & 0x3fffffff);
    }

    private static void deleteOutputs(List<SharedFile> outputs) {
        for (SharedFile output : outputs) output.file.delete();
    }
}
