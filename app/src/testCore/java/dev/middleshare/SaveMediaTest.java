package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SaveMediaTest {
    @Test
    public void saveImageButtonLaunchesOpenDocumentPickerForImages() {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = controller.get();
            var saveButton = activity.findViewById(R.id.save_image);
            assertNotNull(saveButton);
            saveButton.performClick();
            Intent picker = shadowOf(activity).getNextStartedActivity();
            assertNotNull(picker);
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.getAction());
            assertEquals("image/*", picker.getType());
            assertTrue(picker.hasCategory(Intent.CATEGORY_OPENABLE));
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
