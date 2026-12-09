package dev.middleshare;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.net.Uri;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Unifies outgoing media payload construction, targeted Favorite handoff, and chooser fallback. */
final class OutgoingShareDispatcher {
    enum Outcome {
        TARGETED,
        CHOOSER,
        FAILED
    }

    private OutgoingShareDispatcher() {}

    static Intent buildOutgoingPayload(List<SharedFile> outputs) {
        if (outputs.isEmpty()) throw new IllegalArgumentException("No files to share");
        String mime = outputs.get(0).mime;
        ArrayList<Uri> streams = new ArrayList<>();
        for (SharedFile output : outputs) {
            streams.add(output.uri);
            if (!mime.equals(output.mime)) {
                String type = mime.substring(0, mime.indexOf('/'));
                mime = output.mime.startsWith(type + "/") ? type + "/*" : "*/*";
            }
        }
        Intent intent =
                new Intent(outputs.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        intent.setType(mime);
        if (outputs.size() == 1) intent.putExtra(Intent.EXTRA_STREAM, streams.get(0));
        else intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, streams);
        ClipData clip =
                new ClipData(
                        "Shared files", new String[] {mime}, new ClipData.Item(streams.get(0)));
        for (int i = 1; i < streams.size(); i++) clip.addItem(new ClipData.Item(streams.get(i)));
        intent.setClipData(clip);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return intent;
    }

    static Intent buildChooser(
            Context context, List<SharedFile> outputs, IntentSender onChosen) {
        Intent outgoing = buildOutgoingPayload(outputs);
        String label;
        if (outgoing.getType().startsWith("video/")) {
            label = "Share video";
        } else if (outgoing.getType().startsWith("audio/")) {
            label = "Share audio";
        } else {
            label = "Share image" + (outputs.size() > 1 ? "s" : "");
        }
        Intent chooser = Intent.createChooser(outgoing, label, onChosen);
        chooser.putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS, ShareIdentity.selfShareEntries(context));
        chooser.setClipData(outgoing.getClipData());
        chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return chooser;
    }

    static Intent buildTargeted(
            Context context, List<SharedFile> outputs, ComponentName target) {
        Intent payload = buildOutgoingPayload(outputs);
        if (!ShareDestinations.available(context, target, payload)) {
            // Some media receivers require a content scheme as well as a MIME type.
            payload.setDataAndType(outputs.get(0).uri, payload.getType());
            if (!ShareDestinations.available(context, target, payload)) return null;
        }
        return payload.setComponent(target);
    }

    static Outcome dispatch(
            Activity activity,
            List<SharedFile> outputs,
            ComponentName destination,
            IntentSender onChooserTargetPicked,
            int requestCode) {
        if (destination != null) {
            Intent targeted = buildTargeted(activity, outputs, destination);
            if (targeted != null) {
                try {
                    activity.startActivityForResult(targeted, requestCode);
                    return Outcome.TARGETED;
                } catch (ActivityNotFoundException | SecurityException ignored) {
                    // The app may have changed since the user selected it.
                }
            }
            Toast.makeText(activity, R.string.destination_unavailable, Toast.LENGTH_LONG).show();
        }
        try {
            activity.startActivityForResult(
                    buildChooser(activity, outputs, onChooserTargetPicked), requestCode);
            return Outcome.CHOOSER;
        } catch (ActivityNotFoundException | SecurityException e) {
            return Outcome.FAILED;
        }
    }

    static Intent buildTextChooser(Context context, String text) {
        Intent outgoing =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text);
        Intent chooser = Intent.createChooser(outgoing, "Share clean link");
        chooser.putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS, ShareIdentity.selfShareEntries(context));
        return chooser;
    }

    static boolean dispatchText(Activity activity, String text, int requestCode) {
        return dispatchText(activity, text, null, requestCode);
    }

    static boolean dispatchText(
            Activity activity, String text, ComponentName target, int requestCode) {
        if (target != null) {
            Intent targeted =
                    new Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, text);
            if (ShareDestinations.available(activity, target, targeted)) {
                targeted.setComponent(target);
                try {
                    activity.startActivityForResult(targeted, requestCode);
                    return true;
                } catch (ActivityNotFoundException | SecurityException ignored) {
                    /* Fall back to chooser if destination became unavailable. */
                }
            }
            Toast.makeText(activity, R.string.destination_unavailable, Toast.LENGTH_LONG).show();
        }
        try {
            activity.startActivityForResult(buildTextChooser(activity, text), requestCode);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
