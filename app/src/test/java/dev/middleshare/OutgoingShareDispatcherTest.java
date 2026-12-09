package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Parcelable;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class OutgoingShareDispatcherTest {
    private Context context;

    @Before
    public void setup() {
        context = RuntimeEnvironment.getApplication();
    }

    private SharedFile file(String extension, String mime) {
        return new SharedFile(
                context,
                new File(MediaCache.sharedDirectory(context), UUID.randomUUID() + "." + extension),
                mime);
    }

    @Test
    public void buildsSingleAndBatchPayloadsWithClipDataAndReadGrants() {
        SharedFile jpg = file("jpg", "image/jpeg");
        Intent single = OutgoingShareDispatcher.buildOutgoingPayload(List.of(jpg));
        assertEquals(Intent.ACTION_SEND, single.getAction());
        assertEquals("image/jpeg", single.getType());
        assertEquals(jpg.uri, single.getParcelableExtra(Intent.EXTRA_STREAM));
        assertEquals(jpg.uri, single.getClipData().getItemAt(0).getUri());
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, single.getFlags());

        SharedFile png = file("png", "image/png");
        Intent batch = OutgoingShareDispatcher.buildOutgoingPayload(List.of(jpg, png));
        assertEquals(Intent.ACTION_SEND_MULTIPLE, batch.getAction());
        assertEquals("image/*", batch.getType());
        assertEquals(2, batch.getParcelableArrayListExtra(Intent.EXTRA_STREAM).size());
        assertEquals(2, batch.getClipData().getItemCount());
        assertTrue((batch.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
    }

    @Test
    public void chooserExcludesAllMiddleShareEntriesIncludingFavoriteShareActivity() {
        Intent chooser =
                OutgoingShareDispatcher.buildChooser(
                        context, List.of(file("png", "image/png")), null);
        assertEquals(Intent.ACTION_CHOOSER, chooser.getAction());
        Parcelable[] excluded = chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS);
        assertNotNull(excluded);
        List<Parcelable> list = Arrays.asList(excluded);
        assertTrue(list.contains(new ComponentName(context, ShareActivity.class)));
        if (!BuildConfig.VIDEO_TOOLS) {
            assertTrue(
                    list.contains(
                            new ComponentName(
                                    context.getPackageName(),
                                    ShareIdentity.FAVORITE_SHARE_ACTIVITY_CLASS)));
        } else {
            assertTrue(
                    list.contains(
                            new ComponentName(
                                    context.getPackageName(),
                                    ShareIdentity.FAVORITE_VIDEO_ACTIVITY_CLASS)));
        }
        assertNotNull(chooser.getClipData());
        assertTrue((chooser.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
    }

    @Test
    public void targetedDispatchHandlesContentSchemeReceiversAndRejectsIncompatibleTargets()
            throws Exception {
        ComponentName contentTarget = new ComponentName("example.content", "example.content.Chat");
        var pm = shadowOf(context.getPackageManager());
        ActivityInfo info = pm.addActivityIfNotPresent(contentTarget);
        info.exported = true;
        info.enabled = true;
        info.applicationInfo.enabled = true;
        var filter = new android.content.IntentFilter(Intent.ACTION_SEND);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        filter.addDataType("image/png");
        filter.addDataScheme("content");
        pm.addIntentFilterForActivity(contentTarget, filter);

        SharedFile png = file("png", "image/png");
        Intent targeted =
                OutgoingShareDispatcher.buildTargeted(context, List.of(png), contentTarget);
        assertNotNull(targeted);
        assertEquals(contentTarget, targeted.getComponent());
        assertEquals(png.uri, targeted.getData());

        assertNull(
                OutgoingShareDispatcher.buildTargeted(
                        context,
                        List.of(png),
                        new ComponentName("missing.app", "missing.app.Send")));
    }

    @Test
    public void textChooserWrapsPlainTextShareAndExcludesMiddleShareEntries() {
        Intent chooser =
                OutgoingShareDispatcher.buildTextChooser(context, "https://example.com/v");
        assertEquals(Intent.ACTION_CHOOSER, chooser.getAction());
        Intent inner = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        assertNotNull(inner);
        assertEquals(Intent.ACTION_SEND, inner.getAction());
        assertEquals("text/plain", inner.getType());
        assertEquals("https://example.com/v", inner.getStringExtra(Intent.EXTRA_TEXT));

        Parcelable[] excluded = chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS);
        assertNotNull(excluded);
        List<Parcelable> list = Arrays.asList(excluded);
        assertTrue(list.contains(new ComponentName(context, ShareActivity.class)));

        Intent audioChooser =
                OutgoingShareDispatcher.buildChooser(
                        context, List.of(file("m4a", "audio/mp4")), null);
        assertEquals("Share audio", audioChooser.getStringExtra(Intent.EXTRA_TITLE));
    }
}
