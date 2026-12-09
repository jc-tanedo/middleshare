package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Looper;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class PasteLinkTest {
    private Context context;
    private ClipboardManager clipboard;

    @Before
    public void setup() {
        context = RuntimeEnvironment.getApplication();
        clipboard = context.getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("empty", ""));
    }

    @Test
    public void clipboardUrlPrefillsAndNonUrlLeavesInputEmpty() {
        clipboard.setPrimaryClip(
                ClipData.newPlainText(
                        "link", "Check this https://www.facebook.com/reel/123/?mibextid=abc"));
        var first = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            first.get().findViewById(R.id.paste_link).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            EditText input = dialog.findViewById(R.id.paste_link_input);
            assertNotNull(input);
            assertEquals(
                    "https://www.facebook.com/reel/123/?mibextid=abc",
                    input.getText().toString());
            dialog.dismiss();
        } finally {
            first.pause().stop().destroy();
        }

        clipboard.setPrimaryClip(ClipData.newPlainText("text", "hello"));
        var second = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            second.get().findViewById(R.id.paste_link).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            EditText input = dialog.findViewById(R.id.paste_link_input);
            assertEquals("", input.getText().toString());
            dialog.dismiss();
        } finally {
            second.pause().stop().destroy();
        }
    }

    @Test
    public void pasteDialogValidatesRoutesContinueAndSharesCleanLink() {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = controller.get();
            activity.findViewById(R.id.paste_link).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            EditText input = dialog.findViewById(R.id.paste_link_input);

            input.setText("not a link");
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            assertTrue(dialog.isShowing());
            assertNotNull(input.getError());
            assertNull(shadowOf(activity).getNextStartedActivity());

            input.setText("Watch https://www.facebook.com/reel/123/?mibextid=abc");
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            assertFalse(dialog.isShowing());
            Intent forwarded = shadowOf(activity).getNextStartedActivity();
            assertNotNull(forwarded);
            assertEquals(Intent.ACTION_SEND, forwarded.getAction());
            assertEquals("text/plain", forwarded.getType());
            assertEquals(ShareActivity.class.getName(), forwarded.getComponent().getClassName());
            assertEquals(
                    "https://www.facebook.com/reel/123/?mibextid=abc",
                    forwarded.getStringExtra(Intent.EXTRA_TEXT));

            activity.findViewById(R.id.paste_link).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog cleanDialog = (AlertDialog) ShadowDialog.getLatestDialog();
            EditText cleanInput = cleanDialog.findViewById(R.id.paste_link_input);
            cleanInput.setText("https://youtu.be/abc?si=track&t=42");
            cleanDialog.getButton(DialogInterface.BUTTON_NEUTRAL).performClick();
            assertFalse(cleanDialog.isShowing());

            Intent chooser = shadowOf(activity).getNextStartedActivity();
            assertNotNull(chooser);
            assertEquals(Intent.ACTION_CHOOSER, chooser.getAction());
            Intent inner = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
            assertNotNull(inner);
            assertEquals("https://youtu.be/abc?t=42", inner.getStringExtra(Intent.EXTRA_TEXT));
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
