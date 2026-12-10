package dev.middleshare;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.*;

import java.io.*;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Foreground editor for one attachment or a ready transfer. */
public final class VideoEditorActivity extends ThemedActivity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LinearLayout page, form;
    private TextView status, range;
    private EditText limit;
    private SeekBar start, end;
    private CheckBox mute;
    private Button export;
    private VideoView player;
    private ImageView poster;
    private MediaPlayer playing;
    private File work, input;
    private int duration;
    private boolean mp4;
    private volatile boolean closed;
    private Future<?> running;

    static Intent forTransfer(Context context, TransferSnapshot snapshot) {
        Intent editor =
                new Intent(context, VideoEditorActivity.class).setData(snapshot.outputs.get(0).uri);
        if (snapshot.destination != null)
            editor.putExtra(VideoAddon.DESTINATION, snapshot.destination.flattenToString());
        return editor;
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        page = Ui.screen(this);
        page.addView(Ui.text(this, "Edit video", 26, Ui.INK, true));
        status = Ui.text(this, "Opening video…", 15, Ui.MUTED, false);
        page.addView(status);
        Ui.gap(this, page, 12);
        form = Ui.card(this, page);
        ((View) form.getParent()).setVisibility(View.GONE);
        Button cancel = Ui.button(this, R.string.cancel, false);
        cancel.setId(R.id.cancel_export);
        cancel.setOnClickListener(v -> finish());
        page.addView(cancel);
        Uri uri = getIntent().getData();
        work = new File(getCacheDir(), "video-" + UUID.randomUUID());
        running =
                worker.submit(
                        () -> {
                            try {
                                MediaCache.cleanExpired(this);
                                if (uri == null || !"content".equals(uri.getScheme()))
                                    throw new IOException("Choose a video attachment.");
                                if ((getPackageName() + ".files").equals(uri.getAuthority())) {
                                    input =
                                            MediaCache.resolveSharedFile(
                                                    this, uri.getLastPathSegment());
                                } else {
                                    if (!work.mkdir())
                                        throw new IOException("Temporary storage is unavailable.");
                                    input = new File(work, "input");
                                    copyAttachment(uri);
                                }
                                MediaMetadataRetriever metadata = new MediaMetadataRetriever();
                                Bitmap frame;
                                try {
                                    metadata.setDataSource(input.getPath());
                                    if (!"yes"
                                            .equals(
                                                    metadata.extractMetadata(
                                                            MediaMetadataRetriever
                                                                    .METADATA_KEY_HAS_VIDEO)))
                                        throw new IOException(
                                                "This file has no readable video track.");
                                    duration =
                                            Integer.parseInt(
                                                    metadata.extractMetadata(
                                                            MediaMetadataRetriever
                                                                    .METADATA_KEY_DURATION));
                                    if (duration < 1)
                                        throw new IOException("Video duration unavailable.");
                                    mp4 =
                                            "video/mp4"
                                                    .equals(
                                                            metadata.extractMetadata(
                                                                    MediaMetadataRetriever
                                                                            .METADATA_KEY_MIMETYPE));
                                    frame =
                                            metadata.getScaledFrameAtTime(
                                                    0,
                                                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                                    480,
                                                    320);
                                } finally {
                                    metadata.release();
                                }
                                runOnUiThread(
                                        () -> {
                                            if (!closed && !isFinishing()) controls(frame, state);
                                        });
                            } catch (IOException | RuntimeException error) {
                                message("Could not open video. " + detail(error));
                            }
                        });
    }

    private void copyAttachment(Uri uri) throws IOException {
        try (InputStream source = getContentResolver().openInputStream(uri);
                OutputStream sink = new FileOutputStream(input)) {
            if (source == null) throw new IOException("No readable attachment.");
            byte[] buffer = new byte[65536];
            long total = 0;
            int count;
            while ((count = source.read(buffer)) != -1) {
                total += count;
                if (closed) throw new InterruptedIOException();
                if (total > VideoExport.MAX_MIB * 1048576L)
                    throw new IOException("Input exceeds 256 MiB.");
                sink.write(buffer, 0, count);
            }
        }
    }

    private void controls(Bitmap frame, Bundle state) {
        status.setText(
                String.format(
                        Locale.getDefault(),
                        "%s  ·  %.1f seconds",
                        android.text.format.Formatter.formatShortFileSize(this, input.length()),
                        duration / 1000d));
        ((View) form.getParent()).setVisibility(View.VISIBLE);
        FrameLayout preview = new FrameLayout(this);
        form.addView(preview, new LinearLayout.LayoutParams(-1, Ui.dp(this, 160)));
        player = new VideoView(this);
        preview.addView(player, new FrameLayout.LayoutParams(-1, -1, android.view.Gravity.CENTER));
        player.setVisibility(View.GONE);
        poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        poster.setImageBitmap(frame);
        preview.addView(poster);
        Button play = Ui.button(this, "Preview selection", false);
        form.addView(play);
        play.setOnClickListener(v -> previewSelection());
        range = Ui.text(this, "", 16, Ui.INK, true);
        form.addView(range);
        start = slider("Start", R.id.clip_start);
        end = slider("End", R.id.clip_end);
        end.setProgress(state == null ? duration : state.getInt("end", duration));
        start.setProgress(state == null ? 0 : state.getInt("start", 0));
        updateRange();
        mute = new CheckBox(this);
        mute.setId(R.id.clip_mute);
        mute.setText("Mute audio");
        mute.setChecked(state != null && state.getBoolean("mute"));
        mute.setOnCheckedChangeListener(
                (button, checked) -> {
                    if (playing != null) playing.setVolume(checked ? 0 : 1, checked ? 0 : 1);
                });
        form.addView(mute);
        form.addView(Ui.text(this, "Maximum file size (MiB)", 15, Ui.INK, true));
        limit = new EditText(this);
        limit.setId(R.id.clip_limit);
        limit.setInputType(InputType.TYPE_CLASS_NUMBER);
        limit.setSingleLine(true);
        limit.setContentDescription("Maximum file size in MiB");
        limit.setText(state == null ? "10" : state.getString("limit", "10"));
        form.addView(limit);
        export = Ui.button(this, "Export MP4", true);
        export.setId(R.id.clip_export);
        export.setOnClickListener(v -> beginExport());
        form.addView(export);
        page.setFocusableInTouchMode(true);
        page.requestFocus();
    }

    private SeekBar slider(String label, int id) {
        form.addView(Ui.text(this, label, 14, Ui.MUTED, false));
        SeekBar bar = new SeekBar(this);
        bar.setId(id);
        bar.setContentDescription(label + " of clip");
        bar.setMax(duration);
        form.addView(bar);
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onStartTrackingTouch(SeekBar s) {
                        stopPreview();
                    }

                    public void onStopTrackingTouch(SeekBar s) {}

                    public void onProgressChanged(SeekBar s, int progress, boolean user) {
                        if (start == null || end == null) return;
                        if (user && start.getProgress() >= end.getProgress()) {
                            if (s == start) start.setProgress(Math.max(0, end.getProgress() - 1));
                            else end.setProgress(Math.min(duration, start.getProgress() + 1));
                        }
                        updateRange();
                    }
                });
        return bar;
    }

    private void updateRange() {
        range.setText(
                String.format(
                        Locale.getDefault(),
                        "Clip   %.2f – %.2f s",
                        start.getProgress() / 1000d,
                        end.getProgress() / 1000d));
    }

    private void previewSelection() {
        stopPreview();
        poster.setVisibility(View.GONE);
        player.setVisibility(View.VISIBLE);
        player.setOnPreparedListener(
                mp -> {
                    playing = mp;
                    float volume = mute.isChecked() ? 0 : 1;
                    mp.setVolume(volume, volume);
                    player.seekTo(start.getProgress());
                    player.start();
                    player.postDelayed(checkEnd, 80);
                });
        player.setOnCompletionListener(mp -> stopPreview());
        player.setOnErrorListener(
                (mp, what, extra) -> {
                    stopPreview();
                    status.setText("Preview unavailable for this format. You can still export.");
                    return true;
                });
        player.setVideoPath(input.getPath());
    }

    private final Runnable checkEnd =
            new Runnable() {
                public void run() {
                    if (player.getCurrentPosition() >= end.getProgress()) stopPreview();
                    else player.postDelayed(this, 80);
                }
            };

    private void stopPreview() {
        playing = null;
        if (player == null) return;
        player.removeCallbacks(checkEnd);
        player.stopPlayback();
        player.setVisibility(View.GONE);
        poster.setVisibility(View.VISIBLE);
    }

    private void beginExport() {
        int size;
        try {
            size = Integer.parseInt(limit.getText().toString());
            if (size < 1 || size > VideoExport.MAX_MIB) throw new NumberFormatException();
        } catch (NumberFormatException invalid) {
            limit.setError("Enter 1–256 MiB");
            return;
        }
        stopPreview();
        int from = start.getProgress(), to = end.getProgress();
        boolean silent = mute.isChecked();
        ((View) form.getParent()).setVisibility(View.GONE);
        status.setText("Preparing MP4…");
        running =
                worker.submit(
                        () -> {
                            File output = null;
                            boolean success = false;
                            try {
                                output = MediaCache.newOutputFile(this, ".mp4");
                                VideoExport.write(
                                        this::encoder,
                                        input,
                                        output,
                                        mp4,
                                        duration,
                                        from,
                                        to,
                                        silent,
                                        size);
                                SharedFile file = new SharedFile(this, output, "video/mp4");
                                runOnUiThread(
                                        () -> {
                                            if (closed || isFinishing()) {
                                                file.file.delete();
                                                return;
                                            }
                                            ((Button) findViewById(R.id.cancel_export))
                                                    .setText("Done");
                                            status.setText(
                                                    String.format(
                                                            Locale.getDefault(),
                                                            "Ready to share · %.2f MiB",
                                                            file.file.length() / 1048576d));
                                            Button share = Ui.button(this, "Share MP4", true);
                                            String target =
                                                    getIntent()
                                                            .getStringExtra(VideoAddon.DESTINATION);
                                            ComponentName favorite =
                                                    target == null
                                                            ? null
                                                            : ComponentName.unflattenFromString(
                                                                    target);
                                            share.setOnClickListener(
                                                    v ->
                                                            OutgoingShareDispatcher.dispatch(
                                                                    this,
                                                                    List.of(file),
                                                                    favorite,
                                                                    null,
                                                                    1));
                                            page.addView(share, page.getChildCount() - 1);
                                        });
                                success = true;
                            } catch (Exception error) {
                                message(detail(error));
                                runOnUiThread(
                                        () -> {
                                            if (!closed)
                                                ((View) form.getParent())
                                                        .setVisibility(View.VISIBLE);
                                        });
                            } finally {
                                if (!success && output != null) output.delete();
                            }
                        });
    }

    private ProcessBuilder encoder() throws IOException {
        try {
            new VideoExtractor.NativeRuntime(this).init();
        } catch (Exception error) {
            throw new IOException("Unable to initialize the video encoder.", error);
        }
        // The bundled FFmpeg links shared libraries from both runtime archives.
        File packages = new File(getNoBackupFilesDir(), "youtubedl-android/packages");
        ProcessBuilder command =
                new ProcessBuilder(
                        new File(getApplicationInfo().nativeLibraryDir, "libffmpeg.so").getPath());
        command.environment()
                .put(
                        "LD_LIBRARY_PATH",
                        new File(packages, "python/usr/lib")
                                + File.pathSeparator
                                + new File(packages, "ffmpeg/usr/lib"));
        return command;
    }

    private static String detail(Exception error) {
        return error instanceof IOException && error.getMessage() != null
                ? error.getMessage()
                : "Check the file and available storage.";
    }

    private void message(String text) {
        runOnUiThread(
                () -> {
                    if (!closed) status.setText(text);
                });
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (limit == null) return;
        state.putInt("start", start.getProgress());
        state.putInt("end", end.getProgress());
        state.putBoolean("mute", mute.isChecked());
        state.putString("limit", limit.getText().toString());
    }

    @Override
    protected void onPause() {
        stopPreview();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        closed = true;
        if (running != null) running.cancel(true);
        worker.execute(() -> MediaCache.deleteTree(work));
        worker.shutdown();
        super.onDestroy();
    }
}
