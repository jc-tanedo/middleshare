package dev.middleshare;

import android.content.ComponentName;

import java.util.Collections;
import java.util.List;

/** Immutable view of a background video Transfer emitted by TransferCoordinator. */
final class TransferSnapshot {
    enum State {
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

    TransferSnapshot(
            String id,
            int notificationId,
            State state,
            int progressPercent,
            String statusText,
            String error,
            ComponentName destination,
            List<SharedFile> outputs) {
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

    TransferSnapshot withProgress(int percent, String status) {
        return new TransferSnapshot(
                id, notificationId, state, percent, status, error, destination, outputs);
    }
}
