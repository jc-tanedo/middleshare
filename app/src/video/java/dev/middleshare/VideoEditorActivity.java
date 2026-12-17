package dev.middleshare;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.annotation.NonNull;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputLayout;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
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
    private LinearProgressIndicator loadingProgress;
    private Ui.Callout readyCallout;
    private TextInputLayout limitLayout;
    private EditText limit;
    private Slider start, end;
    private MaterialSwitch mute;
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
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(page, new ViewGroup.LayoutParams(-1, -2));

        Ui.toolbarScreen(this, getString(R.string.edit_video_title), scroll, this::finish);

        status = Ui.text(this, getString(R.string.opening_video), Ui.Type.BODY_MEDIUM, Ui.MUTED);
        page.addView(status);
        Ui.gap(this, page, 10);

        loadingProgress = Ui.progressIndicator(this);
        loadingProgress.setId(R.id.clip_progress);
        page.addView(loadingProgress, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(this, page, 14);

        form = Ui.card(this, page);
        ((View) form.getParent()).setVisibility(View.GONE);

        readyCallout =
                Ui.callout(
                        this,
                        page,
                        View.NO_ID,
                        R.drawable.ic_check,
                        null,
                        "",
                        Ui.Tone.ACCENT);
        readyCallout.card.setVisibility(View.GONE);

        Ui.gap(this, page, 12);
        Button cancel = Ui.button(this, R.string.cancel, Ui.ButtonStyle.OUTLINED);
        cancel.setId(R.id.cancel_export);
        cancel.setOnClickListener(v -> finish());
        page.addView(cancel, new LinearLayout.LayoutParams(-1, -2));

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
                                showLoadError("Could not open video. " + detail(error));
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
        loadingProgress.setVisibility(View.GONE);
        status.setTextColor(Ui.color(this, Ui.MUTED));
        status.setText(
                getString(
                        R.string.video_meta_format,
                        android.text.format.Formatter.formatShortFileSize(this, input.length()),
                        duration / 1000d));
        ((View) form.getParent()).setVisibility(View.VISIBLE);

        FrameLayout preview = new FrameLayout(this);
        preview.setBackgroundColor(
                Ui.color(this, com.google.android.material.R.attr.colorSurfaceContainerHighest));
        preview.setClipToOutline(true);
        preview.setOutlineProvider(
                new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(
                                0, 0, view.getWidth(), view.getHeight(), Ui.dp(view.getContext(), 12));
                    }
                });
        form.addView(preview, new LinearLayout.LayoutParams(-1, Ui.dp(this, 180)));

        player = new VideoView(this);
        preview.addView(player, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        player.setVisibility(View.GONE);
        poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        poster.setImageBitmap(frame);
        preview.addView(poster, new FrameLayout.LayoutParams(-1, -1));

        Ui.gap(this, form, 14);
        Button play =
                Ui.button(
                        this,
                        R.string.preview_selection,
                        Ui.ButtonStyle.TONAL,
                        R.drawable.ic_play);
        form.addView(play, new LinearLayout.LayoutParams(-1, -2));
        play.setOnClickListener(v -> previewSelection());

        Ui.gap(this, form, 16);
        range = Ui.text(this, "", Ui.Type.TITLE_MEDIUM, Ui.INK);
        range.setFontFeatureSettings("tnum");
        form.addView(range);
        Ui.gap(this, form, 8);

        start = slider(getString(R.string.clip_start_label), R.id.clip_start);
        Ui.gap(this, form, 6);
        end = slider(getString(R.string.clip_end_label), R.id.clip_end);
        int savedEnd = state == null ? duration : state.getInt("end", duration);
        int savedStart = state == null ? 0 : state.getInt("start", 0);
        end.setValue(Math.max(1f, Math.min(duration, savedEnd)));
        start.setValue(Math.max(0f, Math.min(end.getValue() - 1f, savedStart)));
        updateRange();

        Ui.divider(this, form);

        mute =
                Ui.switchRow(
                        this,
                        form,
                        R.id.clip_mute,
                        getString(R.string.mute_audio),
                        null,
                        state != null && state.getBoolean("mute"),
                        (button, checked) -> {
                            if (playing != null) playing.setVolume(checked ? 0 : 1, checked ? 0 : 1);
                        });

        Ui.gap(this, form, 14);
        limitLayout =
                Ui.textField(
                        this,
                        R.id.clip_limit_layout,
                        R.id.clip_limit,
                        getString(R.string.max_file_size_label),
                        getString(R.string.max_file_size_helper),
                        InputType.TYPE_CLASS_NUMBER);
        limit = limitLayout.findViewById(R.id.clip_limit);
        limit.setText(state == null ? "10" : state.getString("limit", "10"));
        form.addView(limitLayout, new LinearLayout.LayoutParams(-1, -2));

        Ui.gap(this, form, 16);
        export =
                Ui.button(
                        this, R.string.export_mp4, Ui.ButtonStyle.FILLED, R.drawable.ic_tune);
        export.setId(R.id.clip_export);
        export.setOnClickListener(v -> beginExport());
        form.addView(export, new LinearLayout.LayoutParams(-1, -2));

        page.setFocusableInTouchMode(true);
        page.requestFocus();
    }

    private Slider slider(String label, int id) {
        form.addView(Ui.text(this, label, Ui.Type.LABEL_MEDIUM, Ui.MUTED));
        Slider bar = new Slider(this);
        bar.setId(id);
        bar.setContentDescription(label + " of clip");
        bar.setValueFrom(0f);
        bar.setValueTo(Math.max(1f, duration));
        bar.setLabelFormatter(
                value -> String.format(Locale.getDefault(), "%.1fs", value / 1000f));
        bar.addOnSliderTouchListener(
                new Slider.OnSliderTouchListener() {
                    @Override
                    public void onStartTrackingTouch(@NonNull Slider s) {
                        stopPreview();
                    }

                    @Override
                    public void onStopTrackingTouch(@NonNull Slider s) {}
                });
        bar.addOnChangeListener(
                (s, value, fromUser) -> {
                    if (start == null || end == null) return;
                    if (fromUser && start.getValue() >= end.getValue()) {
                        if (s == start) start.setValue(Math.max(0f, end.getValue() - 1f));
                        else end.setValue(Math.min(duration, start.getValue() + 1f));
                    }
                    updateRange();
                });
        form.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        return bar;
    }

    private void updateRange() {
        range.setText(
                getString(
                        R.string.clip_range_format,
                        start.getValue() / 1000d,
                        end.getValue() / 1000d));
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
                    player.seekTo(Math.round(start.getValue()));
                    player.start();
                    player.postDelayed(checkEnd, 80);
                });
        player.setOnCompletionListener(mp -> stopPreview());
        player.setOnErrorListener(
                (mp, what, extra) -> {
                    stopPreview();
                    status.setText(R.string.preview_unavailable);
                    return true;
                });
        player.setVideoPath(input.getPath());
    }

    private final Runnable checkEnd =
            new Runnable() {
                public void run() {
                    if (player.getCurrentPosition() >= Math.round(end.getValue())) stopPreview();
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
            size = Integer.parseInt(limit.getText().toString().trim());
            if (size < 1 || size > VideoExport.MAX_MIB) throw new NumberFormatException();
        } catch (NumberFormatException invalid) {
            limitLayout.setError(getString(R.string.max_file_size_error));
            return;
        }
        stopPreview();
        int from = Math.round(start.getValue());
        int to = Math.round(end.getValue());
        boolean silent = mute.isChecked();
        ((View) form.getParent()).setVisibility(View.GONE);
        loadingProgress.setVisibility(View.VISIBLE);
        status.setTextColor(Ui.color(this, Ui.MUTED));
        status.setText(R.string.preparing_mp4);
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
                                            loadingProgress.setVisibility(View.GONE);
                                            status.setVisibility(View.GONE);
                                            readyCallout.set(
                                                    this,
                                                    Ui.Tone.ACCENT,
                                                    R.drawable.ic_check,
                                                    getString(
                                                            R.string.ready_to_share_format,
                                                            file.file.length() / 1048576d),
                                                    null);
                                            readyCallout.card.setVisibility(View.VISIBLE);
                                            ((Button) findViewById(R.id.cancel_export))
                                                    .setText(R.string.done_action);
                                            Button share =
                                                    Ui.button(
                                                            this,
                                                            R.string.share_mp4,
                                                            Ui.ButtonStyle.FILLED,
                                                            R.drawable.ic_share);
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
                                            LinearLayout.LayoutParams shareParams =
                                                    new LinearLayout.LayoutParams(-1, -2);
                                            shareParams.bottomMargin = Ui.dp(this, 8);
                                            page.addView(
                                                    share, page.getChildCount() - 1, shareParams);
                                        });
                                success = true;
                            } catch (Exception error) {
                                showLoadError(detail(error));
                                runOnUiThread(
                                        () -> {
                                            if (!closed) {
                                                ((View) form.getParent())
                                                        .setVisibility(View.VISIBLE);
                                            }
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

    private void showLoadError(String text) {
        runOnUiThread(
                () -> {
                    if (!closed) {
                        loadingProgress.setVisibility(View.GONE);
                        status.setVisibility(View.VISIBLE);
                        status.setTextColor(Ui.color(this, Ui.ERROR));
                        status.setText(text);
                    }
                });
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (limit == null) return;
        state.putInt("start", Math.round(start.getValue()));
        state.putInt("end", Math.round(end.getValue()));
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
