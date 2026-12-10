package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class VideoEditorEntryTest {
    @Test
    public void galleryShareOpensPrivateEditorWithoutCallerSettings() {
        Context context = RuntimeEnvironment.getApplication();
        Uri video = Uri.parse("content://gallery/clip/12");
        Intent share =
                new Intent(Intent.ACTION_SEND)
                        .setType("video/mp4")
                        .putExtra(Intent.EXTRA_STREAM, video)
                        .putExtra(VideoAddon.DESTINATION, "example/malicious");
        try (var controller = Robolectric.buildActivity(ShareActivity.class, share).setup()) {
            Intent editor = shadowOf(controller.get()).getNextStartedActivity();
            assertNotNull(editor);
            assertEquals(
                    "dev.middleshare.VideoEditorActivity", editor.getComponent().getClassName());
            assertEquals(video, editor.getData());
            assertFalse(editor.hasExtra(VideoAddon.DESTINATION));
        }
    }

    @Test
    public void cancelEditorNeverDispatchesMedia() {
        Intent edit = new Intent().setData(Uri.parse("content://gallery/clip/12"));
        try (var controller = Robolectric.buildActivity(VideoEditorActivity.class, edit).setup()) {
            controller.get().findViewById(R.id.cancel_export).performClick();
            assertTrue(controller.get().isFinishing());
            assertNull(shadowOf(controller.get()).getNextStartedActivity());
        }
    }
}
