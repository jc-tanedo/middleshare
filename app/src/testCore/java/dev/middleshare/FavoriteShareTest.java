package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.os.Looper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.util.UUID;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FavoriteShareTest {
    private Context context;
    private final ComponentName target =
            new ComponentName("example.favorite", "example.favorite.Send");

    @Before
    public void setup() throws Exception {
        context = RuntimeEnvironment.getApplication();
        TestEnvironment.installMimeMappings();
        Robolectric.setupContentProvider(ShareProvider.class, context.getPackageName() + ".files");
        var packages = shadowOf(context.getPackageManager());
        ActivityInfo activity = packages.addActivityIfNotPresent(target);
        activity.enabled = true;
        activity.exported = true;
        activity.nonLocalizedLabel = "Favorite receiver";
        activity.applicationInfo.enabled = true;
        var filter = new android.content.IntentFilter(Intent.ACTION_SEND);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        filter.addDataType("image/png");
        packages.addIntentFilterForActivity(target, filter);
    }

    @Test
    public void settingsCanChooseAndClearFavorite() {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            controller.get().findViewById(R.id.favorite_choose).performClick();
            android.widget.GridView grid =
                    ShadowDialog.getLatestDialog().findViewById(R.id.favorite_grid);
            assertNotNull(grid);
            assertNotNull(
                    ((android.widget.ImageView)
                                    ((android.view.ViewGroup)
                                                    grid.getAdapter().getView(0, null, grid))
                                            .getChildAt(0))
                            .getDrawable());
            grid.performItemClick(null, 0, 0);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(target, Settings.getFavorite(context));
            controller.recreate();
            assertEquals(target, Settings.getFavorite(controller.get()));
            controller.get().findViewById(R.id.favorite_clear).performClick();
            assertNull(Settings.getFavorite(context));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private void receiver(
            ComponentName component, String action, String mime, boolean content, String appLabel)
            throws Exception {
        var packages = shadowOf(context.getPackageManager());
        ActivityInfo info = packages.addActivityIfNotPresent(component);
        info.exported = true;
        info.enabled = true;
        info.nonLocalizedLabel = "Chat";
        info.applicationInfo.enabled = true;
        info.applicationInfo.nonLocalizedLabel = appLabel;
        var filter = new android.content.IntentFilter(action);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        filter.addDataType(mime);
        if (content) filter.addDataScheme("content");
        packages.addIntentFilterForActivity(component, filter);
    }

    @Test
    public void pickerIncludesContentAndBatchReceiversAndDistinguishesGenericLabels()
            throws Exception {
        ComponentName content = new ComponentName("example.content", "example.content.Chat");
        ComponentName batch = new ComponentName("example.batch", "example.batch.Chat");
        receiver(content, Intent.ACTION_SEND, "image/jpeg", true, "Content App");
        receiver(batch, Intent.ACTION_SEND_MULTIPLE, "image/png", false, "Batch App");
        var apps = ShareDestinations.catalog(context);
        assertEquals(3, apps.size());
        assertEquals(
                1,
                apps.stream()
                        .filter(entry -> entry.component.getPackageName().equals("example.content"))
                        .count());
        assertEquals(
                1,
                apps.stream()
                        .filter(entry -> entry.component.getPackageName().equals("example.batch"))
                        .count());
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            controller.get().findViewById(R.id.favorite_choose).performClick();
            android.widget.GridView grid =
                    ShadowDialog.getLatestDialog().findViewById(R.id.favorite_grid);
            for (int i = 0; i < grid.getCount(); i++) {
                ShareDestinations.DestinationEntry entry =
                        (ShareDestinations.DestinationEntry) grid.getAdapter().getItem(i);
                if (!entry.component.getPackageName().equals("example.content")) continue;
                var cell = grid.getAdapter().getView(i, null, grid);
                assertEquals("Content App, Chat", cell.getContentDescription());
                grid.performItemClick(cell, i, i);
                assertEquals(content, Settings.getFavorite(context));
                break;
            }
            assertEquals(content, Settings.getFavorite(context));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void enabledAliasWithDisabledManifestDefaultIsSelectableAndCanReceiveAFile()
            throws Exception {
        ComponentName alias = new ComponentName("example.dynamic", "example.dynamic.ShareAlias");
        receiver(alias, Intent.ACTION_SEND, "image/png", false, "Dynamic App");
        var pm = context.getPackageManager();
        var info = shadowOf(pm).addActivityIfNotPresent(alias);
        info.enabled = false;
        pm.setComponentEnabledSetting(
                alias,
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                android.content.pm.PackageManager.DONT_KILL_APP);
        assertFalse(info.enabled);
        assertTrue(ShareDestinations.receiverAllowed(context, info));
        assertTrue(
                ShareDestinations.catalog(context).stream()
                        .anyMatch(app -> alias.equals(app.component)));
        SharedFile file =
                new SharedFile(
                        context,
                        new File(ShareProvider.directory(context), UUID.randomUUID() + ".png"),
                        "image/png");
        assertNotNull(
                OutgoingShareDispatcher.buildTargeted(
                        context, java.util.Collections.singletonList(file), alias));
        pm.setComponentEnabledSetting(
                alias,
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                android.content.pm.PackageManager.DONT_KILL_APP);
        assertFalse(ShareDestinations.receiverAllowed(context, info));
        assertNull(
                OutgoingShareDispatcher.buildTargeted(
                        context, java.util.Collections.singletonList(file), alias));
    }

    @Test
    public void contentReceiverGetsReadableContentIntentAndBatchOnlyReceiverRejectsSingleFile()
            throws Exception {
        ComponentName content = new ComponentName("example.content", "example.content.Chat");
        ComponentName batch = new ComponentName("example.batch", "example.batch.Chat");
        receiver(content, Intent.ACTION_SEND, "image/png", true, "Content App");
        receiver(batch, Intent.ACTION_SEND_MULTIPLE, "image/png", false, "Batch App");
        SharedFile file =
                new SharedFile(
                        context,
                        new File(ShareProvider.directory(context), UUID.randomUUID() + ".png"),
                        "image/png");
        Intent outgoing =
                OutgoingShareDispatcher.buildTargeted(
                        context, java.util.Collections.singletonList(file), content);
        assertNotNull(outgoing);
        assertEquals(content, outgoing.getComponent());
        assertEquals(file.uri, outgoing.getData());
        assertEquals(file.uri, outgoing.getParcelableExtra(Intent.EXTRA_STREAM));
        assertTrue((outgoing.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        assertNull(
                OutgoingShareDispatcher.buildTargeted(
                        context, java.util.Collections.singletonList(file), batch));
        assertNotNull(
                OutgoingShareDispatcher.buildTargeted(
                        context, java.util.Arrays.asList(file, file), batch));
    }

    @Test
    public void imageShortcutProcessesThenSharesOnlyToConfiguredFavorite() throws Exception {
        Settings.setFavorite(context, target);
        ShareProvider.directory(context).mkdirs();
        File image = new File(ShareProvider.directory(context), UUID.randomUUID() + ".png");
        Bitmap bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        try (var output = new FileOutputStream(image)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
        }
        bitmap.recycle();
        Intent incoming =
                new Intent(context, FavoriteShareActivity.class)
                        .setAction(Intent.ACTION_SEND)
                        .setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, ShareProvider.uriFor(context, image))
                        .putExtra(VideoAddon.DESTINATION, "malicious.app/malicious.app.Send");
        var controller = Robolectric.buildActivity(FavoriteShareActivity.class, incoming).setup();
        try {
            Intent outgoing = null;
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (outgoing == null && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle();
                outgoing = shadowOf(controller.get()).getNextStartedActivity();
                Thread.sleep(10);
            }
            assertNotNull(outgoing);
            assertEquals(Intent.ACTION_SEND, outgoing.getAction());
            assertEquals(target, outgoing.getComponent());
            assertEquals("image/png", outgoing.getType());
            assertTrue((outgoing.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
            assertNull(outgoing.getStringExtra(VideoAddon.DESTINATION));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void videoFavoriteHandoffIsExplicitAndProtectedByASignaturePermission()
            throws Exception {
        Settings.setFavorite(context, target);
        var main =
                context.getPackageManager()
                        .getPackageInfo(
                                context.getPackageName(),
                                android.content.pm.PackageManager.GET_SIGNATURES);
        main.signatures =
                new android.content.pm.Signature[] {
                    new android.content.pm.Signature(new byte[] {1})
                };
        shadowOf(context.getPackageManager()).installPackage(main);
        android.content.pm.PackageInfo addon = new android.content.pm.PackageInfo();
        addon.packageName = ShareIdentity.VIDEO_PACKAGE;
        addon.setLongVersionCode(VideoAddon.MIN_VERSION);
        addon.signatures = main.signatures;
        addon.applicationInfo = new android.content.pm.ApplicationInfo();
        addon.applicationInfo.packageName = addon.packageName;
        addon.applicationInfo.enabled = true;
        ActivityInfo addonShare = new ActivityInfo();
        addonShare.name = ShareIdentity.SHARE_ACTIVITY_CLASS;
        addonShare.packageName = addon.packageName;
        addonShare.applicationInfo = addon.applicationInfo;
        addonShare.enabled = true;
        addonShare.exported = true;
        addon.activities = new ActivityInfo[] {addonShare};
        shadowOf(context.getPackageManager()).installPackage(addon);

        Intent incoming =
                new Intent(context, FavoriteShareActivity.class)
                        .setAction(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video");
        var controller = Robolectric.buildActivity(FavoriteShareActivity.class, incoming).setup();
        try {
            Intent next = shadowOf(controller.get()).getNextStartedActivity();
            assertNotNull(next);
            assertEquals(
                    ShareIdentity.FAVORITE_VIDEO_ACTIVITY_CLASS,
                    next.getComponent().getClassName());
            assertEquals(target.flattenToString(), next.getStringExtra(VideoAddon.DESTINATION));
            var permission =
                    context.getPackageManager()
                            .getPermissionInfo(VideoAddon.FAVORITE_PERMISSION, 0);
            assertEquals(
                    android.content.pm.PermissionInfo.PROTECTION_SIGNATURE,
                    permission.protectionLevel
                            & android.content.pm.PermissionInfo.PROTECTION_MASK_BASE);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void multipleFavoritesPublishAndClearDirectShareShortcutsAndManifestMetadata()
            throws Exception {
        ComponentName second = new ComponentName("example.second", "example.second.Send");
        receiver(second, Intent.ACTION_SEND, "image/png", false, "Second App");

        var mainInfo =
                context.getPackageManager()
                        .getActivityInfo(
                                new ComponentName(context, MainActivity.class),
                                android.content.pm.PackageManager.GET_META_DATA);
        assertNotNull(mainInfo.metaData);
        assertEquals(R.xml.shortcuts, mainInfo.metaData.getInt("android.app.shortcuts"));

        Settings.setFavorite(context, target);
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = controller.get();
            assertNotNull(activity.findViewById(R.id.favorites_list));
            activity.findViewById(R.id.favorite_add).performClick();
            shadowOf(Looper.getMainLooper()).idle();

            android.widget.GridView grid =
                    ShadowDialog.getLatestDialog().findViewById(R.id.favorite_grid);
            assertNotNull(grid);
            for (int i = 0; i < grid.getCount(); i++) {
                ShareDestinations.DestinationEntry entry =
                        (ShareDestinations.DestinationEntry) grid.getAdapter().getItem(i);
                if (second.equals(entry.component)) {
                    grid.performItemClick(null, i, i);
                    shadowOf(Looper.getMainLooper()).idle();
                    break;
                }
            }

            assertEquals(java.util.List.of(target, second), Settings.getFavorites(context));
            android.content.pm.ShortcutManager shortcuts =
                    context.getSystemService(android.content.pm.ShortcutManager.class);
            var published = shortcuts.getDynamicShortcuts();
            assertEquals(2, published.size());
            assertTrue(
                    published.stream()
                            .allMatch(
                                    info ->
                                            info.getCategories()
                                                    .contains(FavoriteShortcuts.SHARE_CATEGORY)));
            java.util.Map<String, Integer> ranks = new java.util.HashMap<>();
            for (var info : published) ranks.put(info.getId(), info.getRank());
            assertEquals(
                    java.util.Map.of(
                            FavoriteShortcuts.shortcutIdFor(target),
                            0,
                            FavoriteShortcuts.shortcutIdFor(second),
                            1),
                    ranks);

            activity.findViewById(R.id.favorite_clear).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(Settings.getFavorites(context).isEmpty());
            assertTrue(shortcuts.getDynamicShortcuts().isEmpty());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void favoriteProfileChangesOutputOfSelectedShortcut() throws Exception {
        Settings.setFavorite(context, target);
        FavoriteProfile.save(
                context, target, FavoriteProfile.Images.COMPACT_PRIVATE, VideoQuality.MOBILE);
        ShareProvider.directory(context).mkdirs();
        File image = new File(ShareProvider.directory(context), UUID.randomUUID() + ".png");
        Bitmap bitmap = Bitmap.createBitmap(1600, 20, Bitmap.Config.ARGB_8888);
        try (var output = new FileOutputStream(image)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
        }
        bitmap.recycle();
        Intent incoming =
                new Intent(context, FavoriteShareActivity.class)
                        .setAction(Intent.ACTION_SEND)
                        .setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, ShareProvider.uriFor(context, image))
                        .putExtra(VideoAddon.DESTINATION, "malicious.app/malicious.app.Send");
        var controller = Robolectric.buildActivity(FavoriteShareActivity.class, incoming).setup();
        try {
            Intent outgoing = null;
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (outgoing == null && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle();
                outgoing = shadowOf(controller.get()).getNextStartedActivity();
                Thread.sleep(10);
            }
            assertNotNull(outgoing);
            assertEquals(Intent.ACTION_SEND, outgoing.getAction());
            assertEquals(target, outgoing.getComponent());
            assertEquals("image/png", outgoing.getType());
            assertTrue((outgoing.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
            android.net.Uri result = outgoing.getParcelableExtra(Intent.EXTRA_STREAM);
            try (var stream = context.getContentResolver().openInputStream(result)) {
                assertEquals(1280, android.graphics.BitmapFactory.decodeStream(stream).getWidth());
            }
            assertEquals(Settings.ImageQuality.HIGH, Settings.getImageQuality(context));
            assertEquals(
                    "MOBILE",
                    VideoAddon.favoriteShare(context, "https://example.com/v", target)
                            .getStringExtra(VideoAddon.QUALITY));
            Settings.setVideoQuality(context, "example.com", VideoQuality.STANDARD);
            assertEquals(
                    "STANDARD",
                    VideoAddon.favoriteShare(context, "https://example.com/v", target)
                            .getStringExtra(VideoAddon.QUALITY));
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
