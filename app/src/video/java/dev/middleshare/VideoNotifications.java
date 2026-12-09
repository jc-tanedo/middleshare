package dev.middleshare;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

/** Pure TransferSnapshot-to-Notification presenter; no status text parsing. */
final class VideoNotifications {
    static boolean shouldRequest(Context context) {
        return Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED
                && !Settings.wasNotificationPrompted(context);
    }

    static void markPrompted(Context context) {
        Settings.markNotificationPrompted(context);
    }

    static boolean allowed(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) return false;
        var channel = manager.getNotificationChannel(VideoDownloadService.CHANNEL);
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static void createChannel(Context context) {
        NotificationChannel channel =
                new NotificationChannel(
                        VideoDownloadService.CHANNEL,
                        context.getString(R.string.transfer_channel),
                        NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(context.getString(R.string.transfer_channel_description));
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    static void publish(Context context, TransferSnapshot snapshot) {
        if (snapshot.removed() || !allowed(context)) return;
        createChannel(context);
        try {
            context.getSystemService(NotificationManager.class)
                    .notify(snapshot.notificationId, notification(context, snapshot));
        } catch (SecurityException ignored) {
            /* The UI and saved download list remain usable without notifications. */
        }
    }

    private static PendingIntent open(
            Context context, TransferSnapshot snapshot, String action) {
        Intent intent =
                new Intent(context, VideoDownloadActivity.class)
                        .setAction(action)
                        .setData(Uri.parse("middleshare://transfer/" + snapshot.id + "/" + action))
                        .putExtra(VideoDownloadActivity.TRANSFER, snapshot.id);
        return PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent cancel(Context context, TransferSnapshot snapshot) {
        Intent intent =
                new Intent(context, VideoDownloadService.class)
                        .setAction(VideoDownloadService.CANCEL)
                        .setData(Uri.parse("middleshare://transfer/" + snapshot.id + "/cancel"))
                        .putExtra(VideoDownloadActivity.TRANSFER, snapshot.id);
        return PendingIntent.getService(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static Notification notification(Context context, TransferSnapshot snapshot) {
        boolean done = snapshot.completed();
        Notification.Builder builder =
                new Notification.Builder(context, VideoDownloadService.CHANNEL)
                        .setSmallIcon(R.drawable.ic_download_notification)
                        .setOnlyAlertOnce(true)
                        .setVisibility(Notification.VISIBILITY_PRIVATE)
                        .setOngoing(true)
                        .setCategory(
                                done
                                        ? Notification.CATEGORY_STATUS
                                        : Notification.CATEGORY_PROGRESS)
                        .setContentTitle(
                                context.getString(
                                        done
                                                ? (snapshot.ready()
                                                        ? R.string.transfer_ready
                                                        : R.string.transfer_failed)
                                                : (snapshot.queued()
                                                        ? R.string.transfer_queued_title
                                                        : R.string.preparing_video)))
                        .setContentText(
                                done
                                        ? (snapshot.ready()
                                                ? readyContentText(context, snapshot)
                                                : snapshot.error)
                                        : snapshot.statusText)
                        .setContentIntent(
                                open(
                                        context,
                                        snapshot,
                                        done
                                                ? VideoDownloadActivity.SEND_READY
                                                : VideoDownloadActivity.OPEN));
        if (snapshot.destination != null)
            builder.setSubText(ShareDestinations.label(context, snapshot.destination));
        if (done) {
            if (snapshot.ready()) {
                builder.addAction(
                        new Notification.Action.Builder(
                                        null,
                                        context.getString(R.string.transfer_send),
                                        open(context, snapshot, VideoDownloadActivity.SEND_READY))
                                .build());
                builder.addAction(
                        new Notification.Action.Builder(
                                        null,
                                        context.getString(R.string.transfer_save),
                                        open(context, snapshot, VideoDownloadActivity.SAVE_READY))
                                .build());
            }
            builder.addAction(
                    new Notification.Action.Builder(
                                    null,
                                    context.getString(R.string.transfer_discard),
                                    cancel(context, snapshot))
                            .build());
            builder.setDeleteIntent(cancel(context, snapshot));
        } else {
            if (!snapshot.queued() && snapshot.progressPercent >= 0) {
                builder.setProgress(100, Math.min(100, snapshot.progressPercent), false);
            } else {
                builder.setProgress(0, 0, true);
            }
            builder.addAction(
                    new Notification.Action.Builder(
                                    null,
                                    context.getString(R.string.cancel),
                                    cancel(context, snapshot))
                            .build());
        }
        return builder.build();
    }

    private static String readyContentText(Context context, TransferSnapshot snapshot) {
        long bytes = snapshot.totalBytes();
        if (bytes <= 0) return context.getString(R.string.transfer_tap_send);
        String size = android.text.format.Formatter.formatShortFileSize(context, bytes);
        if (snapshot.sourceHost != null && !snapshot.sourceHost.isEmpty()) {
            return snapshot.sourceHost
                    + " · "
                    + size
                    + " · "
                    + context.getString(R.string.transfer_tap_send);
        }
        return size + " · " + context.getString(R.string.transfer_tap_send);
    }
}
