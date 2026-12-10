package dev.middleshare;

import android.content.ComponentName;
import android.content.Context;
import android.text.format.Formatter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable view of a background video Transfer emitted by TransferCoordinator. */
final class TransferSnapshot {
    enum State {
        QUEUED,
        RUNNING,
        READY,
        FAILED,
        REMOVED
    }

    final String id;
    final int notificationId;
    final State state;
    final int progressPercent;
    final String statusText;
    final String error;
    final ComponentName destination;
    final List<SharedFile> outputs;
    final String sourceHost;
    final boolean canRetry;
    final boolean editBeforeShare;

    TransferSnapshot(
            String id,
            int notificationId,
            State state,
            int progressPercent,
            String statusText,
            String error,
            ComponentName destination,
            List<SharedFile> outputs) {
        this(
                id,
                notificationId,
                state,
                progressPercent,
                statusText,
                error,
                destination,
                outputs,
                null,
                false,
                false);
    }

    TransferSnapshot(
            String id,
            int notificationId,
            State state,
            int progressPercent,
            String statusText,
            String error,
            ComponentName destination,
            List<SharedFile> outputs,
            String sourceHost,
            boolean canRetry,
            boolean editBeforeShare) {
        this.editBeforeShare = editBeforeShare;
        this.id = id;
        this.notificationId = notificationId;
        this.state = state;
        this.progressPercent = progressPercent;
        this.statusText = statusText;
        this.error = error;
        this.destination = destination;
        this.outputs =
                outputs == null
                        ? Collections.emptyList()
                        : Collections.unmodifiableList(outputs);
        this.sourceHost = sourceHost;
        this.canRetry = canRetry;
    }

    boolean queued() {
        return state == State.QUEUED;
    }

    boolean active() {
        return state == State.QUEUED || state == State.RUNNING;
    }

    boolean completed() {
        return state == State.READY || state == State.FAILED;
    }

    boolean ready() {
        return state == State.READY && error == null && !outputs.isEmpty();
    }

    boolean removed() {
        return state == State.REMOVED;
    }

    long totalBytes() {
        long total = 0;
        for (SharedFile output : outputs) {
            if (output.file != null && output.file.isFile()) {
                total += output.file.length();
            }
        }
        return total;
    }

    boolean isAudio() {
        for (SharedFile output : outputs) {
            if (output.mime != null && output.mime.startsWith("audio/")) {
                return true;
            }
        }
        return false;
    }

    String summaryDetail(Context context) {
        List<String> parts = new ArrayList<>();
        if (state == State.FAILED) {
            if (sourceHost != null && !sourceHost.isEmpty()) parts.add(sourceHost);
            if (error != null && !error.isEmpty()) parts.add(error);
            return String.join(" · ", parts);
        }
        if (ready()) {
            if (sourceHost != null && !sourceHost.isEmpty()) parts.add(sourceHost);
            parts.add(isAudio() ? "Audio" : "Video");
            long bytes = totalBytes();
            if (bytes > 0) parts.add(Formatter.formatShortFileSize(context, bytes));
            return String.join(" · ", parts);
        }
        return sourceHost == null ? "" : sourceHost;
    }

    TransferSnapshot withProgress(int percent, String status) {
        return new TransferSnapshot(
                id,
                notificationId,
                state,
                percent,
                status,
                error,
                destination,
                outputs,
                sourceHost,
                canRetry,
                editBeforeShare);
    }
}
