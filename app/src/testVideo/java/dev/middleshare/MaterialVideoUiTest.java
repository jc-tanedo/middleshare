package dev.middleshare;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.radiobutton.MaterialRadioButton;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class MaterialVideoUiTest {
    private Context app;
    private File storeDir;

    @Before
    public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        Settings.setTheme(app, Settings.Theme.LIGHT);
        Settings.setDynamicColor(app, false);
        shadowOf(RuntimeEnvironment.getApplication())
                .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        storeDir =
                Files.createTempDirectory(app.getNoBackupFilesDir().toPath(), "m3-video-ui-")
                        .toFile();
    }

    @After
    public void tearDown() {
        VideoQualityActivity.setLookupFactoryForTest(null);
        TransferCoordinator.resetSharedForTests();
        MediaCache.deleteTree(storeDir);
    }

    @Test
    public void videoQualitySheetUsesMaterial3ControlsAndErrorCallout() {
        VideoQualityActivity.setLookupFactoryForTest(
                (ctx, link) ->
                        new VideoExtractor.FormatLookup(
                                () -> {
                                    throw new IOException("Lookup failed");
                                },
                                () -> {},
                                Runnable::run,
                                Runnable::run));
        Intent intent =
                new Intent(app, VideoQualityActivity.class)
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video")
                        .putExtra(VideoAddon.QUALITY, VideoQuality.CUSTOM.name());
        try (var controller = Robolectric.buildActivity(VideoQualityActivity.class, intent).setup()) {
            VideoQualityActivity activity = controller.get();
            assertNotNull(activity.findViewById(R.id.sheet_drag_handle));
            assertTrue(activity.findViewById(R.id.video_custom) instanceof MaterialRadioButton);

            View editCheck = activity.findViewById(R.id.edit_before_share);
            assertTrue(editCheck instanceof MaterialCheckBox);
            assertEquals(
                    MaterialColors.getColor(
                            activity, com.google.android.material.R.attr.colorOnSurface, 0),
                    ((MaterialCheckBox) editCheck).getCurrentTextColor());

            MaterialCardView callout = activity.findViewById(R.id.video_format_callout);
            assertNotNull(callout);
            assertEquals(
                    MaterialColors.getColor(
                            activity, com.google.android.material.R.attr.colorErrorContainer, 0),
                    callout.getCardBackgroundColor().getDefaultColor());
        }
    }

    @Test
    public void transfersActivityUsesToolbarCalloutStatusPillAndFullWidthButtons()
            throws Exception {
        VideoExtractor.Runtime runtime =
                new VideoExtractor.Runtime() {
                    @Override
                    public void init() {}

                    @Override
                    public void download(
                            VideoExtractor.DownloadSpec spec,
                            String id,
                            VideoExtractor.ProgressListener p)
                            throws Exception {
                        Files.write(
                                new File(spec.workDir, "video.mp4").toPath(),
                                new byte[] {1, 2, 3});
                    }

                    @Override
                    public String inspectFormats(String url, String id) {
                        return null;
                    }

                    @Override
                    public void cancel(String id) {}
                };
        TransferCoordinator coord =
                new TransferCoordinator(
                        app,
                        storeDir,
                        () ->
                                new VideoExtractor(
                                        app,
                                        runtime,
                                        System::currentTimeMillis,
                                        path -> 2L * 1024 * 1024 * 1024,
                                        url -> url,
                                        10L),
                        System::currentTimeMillis,
                        System::currentTimeMillis,
                        Runnable::run,
                        Runnable::run,
                        new TransferCoordinator.NotificationSink() {
                            @Override
                            public void publish(TransferSnapshot snapshot) {}

                            @Override
                            public void cancel(int notificationId) {}
                        });
        TransferCoordinator.setSharedForTests(coord);

        try (var emptyController = Robolectric.buildActivity(VideoTransfersActivity.class).setup()) {
            VideoTransfersActivity empty = emptyController.get();
            MaterialToolbar toolbar = empty.findViewById(R.id.top_app_bar);
            assertNotNull(toolbar);
            assertEquals(View.VISIBLE, empty.findViewById(R.id.transfers_empty).getVisibility());
            navButton(toolbar).performClick();
            assertTrue(empty.isFinishing());
        }

        TransferSnapshot ready =
                coord.start("https://example.org/v", VideoQuality.BEST, null, false, null);
        try (var readyController = Robolectric.buildActivity(VideoTransfersActivity.class).setup()) {
            VideoTransfersActivity activity = readyController.get();
            TextView pill = activity.findViewById(R.id.transfer_status_pill);
            assertNotNull(pill);
            assertEquals(View.VISIBLE, pill.getVisibility());

            View open = activity.findViewById(R.id.transfer_open);
            assertNotNull(open);
            ViewGroup cardBody = (ViewGroup) open.getParent();
            for (int i = 0; i < cardBody.getChildCount(); i++) {
                View child = cardBody.getChildAt(i);
                if (child instanceof Button && child.getVisibility() == View.VISIBLE) {
                    assertEquals(
                            LinearLayout.LayoutParams.MATCH_PARENT, child.getLayoutParams().width);
                }
            }
        } finally {
            coord.discard(ready.id);
        }
    }

    @Test
    public void videoEditorUsesPinnedTopAppBarAndCancelButton() {
        Intent edit = new Intent().setData(Uri.parse("content://gallery/clip/12"));
        try (var controller = Robolectric.buildActivity(VideoEditorActivity.class, edit).setup()) {
            VideoEditorActivity activity = controller.get();
            MaterialToolbar toolbar = activity.findViewById(R.id.top_app_bar);
            assertNotNull(toolbar);
            activity.findViewById(R.id.cancel_export).performClick();
            assertTrue(activity.isFinishing());
        }
    }

    private static ImageButton navButton(MaterialToolbar toolbar) {
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            if (toolbar.getChildAt(i) instanceof ImageButton) {
                return (ImageButton) toolbar.getChildAt(i);
            }
        }
        throw new AssertionError("Missing navigation button on MaterialToolbar");
    }
}
