package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ShareRouterTest {
    private Context context;
    private final Uri imageUri = Uri.parse("content://images/photo/1");
    private final ComponentName favorite =
            new ComponentName("example.favorite", "example.favorite.Send");

    @Before
    public void setup() throws Exception {
        context = RuntimeEnvironment.getApplication();
        var main =
                context.getPackageManager()
                        .getPackageInfo(
                                context.getPackageName(), PackageManager.GET_SIGNATURES);
        main.signatures = new Signature[] {new Signature(new byte[] {1})};
        shadowOf(context.getPackageManager()).installPackage(main);
    }

    private void installAddon(int signatureByte) {
        PackageInfo addon = new PackageInfo();
        addon.packageName = ShareIdentity.VIDEO_PACKAGE;
        addon.setLongVersionCode(VideoAddon.MIN_VERSION);
        addon.signatures = new Signature[] {new Signature(new byte[] {(byte) signatureByte})};
        addon.applicationInfo = new ApplicationInfo();
        addon.applicationInfo.packageName = addon.packageName;
        addon.applicationInfo.enabled = true;
        ActivityInfo activity = new ActivityInfo();
        activity.name = ShareIdentity.SHARE_ACTIVITY_CLASS;
        activity.packageName = addon.packageName;
        activity.applicationInfo = addon.applicationInfo;
        activity.enabled = true;
        activity.exported = true;
        addon.activities = new ActivityInfo[] {activity};
        shadowOf(context.getPackageManager()).installPackage(addon);
    }

    @Test
    public void onePassParserReadsImagesClipFallbackAndGivesAttachmentPrecedenceOverLink()
            throws Exception {
        Intent captionedImage =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.com/video")
                        .putExtra(Intent.EXTRA_STREAM, imageUri);
        var parsed = ShareRouter.parsePayload(captionedImage);
        assertEquals(List.of(imageUri), parsed.images);
        assertNull(parsed.videoLink);

        Intent clipImage = new Intent(Intent.ACTION_SEND);
        clipImage.setClipData(ClipData.newRawUri("Image", imageUri));
        assertEquals(List.of(imageUri), ShareRouter.parsePayload(clipImage).images);

        Intent clipLink = new Intent(Intent.ACTION_SEND);
        clipLink.setClipData(ClipData.newPlainText("Link", "https://example.com/video_(one)"));
        assertEquals("https://example.com/video_(one)", ShareRouter.parsePayload(clipLink).videoLink);

        Intent captionedLink =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "Watch (https://youtu.be/abc?t=2).");
        assertEquals("https://youtu.be/abc?t=2", ShareRouter.parsePayload(captionedLink).videoLink);
    }

    @Test
    public void onePassParserRejectsMalformedMultipleOversizedAndNonContentPayloads() {
        assertThrows(
                IOException.class, () -> ShareRouter.parsePayload(new Intent(Intent.ACTION_VIEW)));
        assertThrows(
                IOException.class,
                () ->
                        ShareRouter.parsePayload(
                                new Intent(Intent.ACTION_SEND)
                                        .putExtra(
                                                Intent.EXTRA_TEXT,
                                                "https://a.example/v https://b.example/v")));
        assertThrows(
                IOException.class,
                () ->
                        ShareRouter.parsePayload(
                                new Intent(Intent.ACTION_SEND)
                                        .putExtra(
                                                Intent.EXTRA_TEXT,
                                                "https://user:pass@example.com/v")));
        assertThrows(
                IOException.class,
                () ->
                        ShareRouter.parsePayload(
                                new Intent(Intent.ACTION_SEND)
                                        .putExtra(Intent.EXTRA_STREAM, Uri.parse("file:///a.png"))));

        ArrayList<Uri> tooMany = new ArrayList<>();
        for (int i = 0; i <= ShareRouter.MAX_IMAGES; i++) tooMany.add(imageUri);
        assertThrows(
                IOException.class,
                () ->
                        ShareRouter.parsePayload(
                                new Intent(Intent.ACTION_SEND_MULTIPLE)
                                        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, tooMany)));
    }

    @Test
    public void publicShareIgnoresForgedConfirmationDestinationAndFormatExtras() {
        Intent forged =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video")
                        .putExtra("dev.middleshare.CONFIRMED", true)
                        .putExtra(VideoAddon.DESTINATION, "malicious.app/malicious.app.Send")
                        .putExtra(VideoAddon.FORMAT, "137");

        var decision =
                ShareRouter.route(context, ShareRouter.Entry.PUBLIC_SHARE, forged, true);
        assertEquals(ShareRouter.Decision.Kind.QUALITY_CONFIRMATION, decision.kind);
        assertNull(decision.intent.getStringExtra(VideoAddon.DESTINATION));
        assertNull(decision.intent.getStringExtra(VideoAddon.FORMAT));
    }

    @Test
    public void coreFavoriteShortcutUsesSavedFavoriteAndNeverCallerDestination() {
        Settings.setFavorite(context, favorite);
        installAddon(1);
        Intent incoming =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video")
                        .putExtra(VideoAddon.DESTINATION, "malicious.app/malicious.app.Send");

        var decision =
                ShareRouter.route(
                        context, ShareRouter.Entry.CORE_FAVORITE_SHORTCUT, incoming, false);
        assertEquals(ShareRouter.Decision.Kind.ADDON_HANDOFF, decision.kind);
        assertEquals(
                ShareIdentity.FAVORITE_VIDEO_ACTIVITY_CLASS,
                decision.intent.getComponent().getClassName());
        assertEquals(
                favorite.flattenToString(),
                decision.intent.getStringExtra(VideoAddon.DESTINATION));

        // Untrusted add-on signature drops back to add-on install prompt (core -> video package).
        if (!BuildConfig.VIDEO_TOOLS) {
            installAddon(2);
            var untrusted =
                    ShareRouter.route(
                            context, ShareRouter.Entry.CORE_FAVORITE_SHORTCUT, incoming, false);
            assertEquals(ShareRouter.Decision.Kind.ADDON_INSTALL_REQUIRED, untrusted.kind);
        }
    }

    @Test
    public void signedFavoriteVideoPreservesTrustedDestinationAcrossPresetsAndCustom() {
        Intent custom =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video")
                        .putExtra(VideoAddon.QUALITY, "CUSTOM")
                        .putExtra(VideoAddon.DESTINATION, favorite.flattenToString());
        var customDecision =
                ShareRouter.route(
                        context, ShareRouter.Entry.SIGNED_FAVORITE_VIDEO, custom, true);
        assertEquals(ShareRouter.Decision.Kind.QUALITY_CONFIRMATION, customDecision.kind);
        assertEquals(
                favorite.flattenToString(),
                customDecision.intent.getStringExtra(VideoAddon.DESTINATION));

        Intent preset =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video")
                        .putExtra(VideoAddon.QUALITY, "MOBILE")
                        .putExtra(VideoAddon.DESTINATION, favorite.flattenToString());
        var presetDecision =
                ShareRouter.route(
                        context, ShareRouter.Entry.SIGNED_FAVORITE_VIDEO, preset, true);
        assertEquals(ShareRouter.Decision.Kind.VIDEO_TRANSFER, presetDecision.kind);
        assertEquals(VideoQuality.MOBILE, presetDecision.quality);
        assertEquals(favorite, presetDecision.destination);
    }

    @Test
    public void privateVideoDownloadSupportsBothResumedTransferAndConfirmedStart() {
        Intent resume = new Intent().putExtra(ShareIdentity.EXTRA_TRANSFER, "abc");
        var resumeDecision =
                ShareRouter.route(
                        context, ShareRouter.Entry.PRIVATE_VIDEO_DOWNLOAD, resume, true);
        assertEquals(ShareRouter.Decision.Kind.VIDEO_TRANSFER, resumeDecision.kind);
        assertEquals("abc", resumeDecision.transferId);

        Intent start =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video")
                        .putExtra(VideoAddon.QUALITY, "CUSTOM")
                        .putExtra(VideoAddon.FORMAT, "137")
                        .putExtra(VideoAddon.AUDIO, true);
        var startDecision =
                ShareRouter.route(
                        context, ShareRouter.Entry.PRIVATE_VIDEO_DOWNLOAD, start, true);
        assertEquals(ShareRouter.Decision.Kind.VIDEO_TRANSFER, startDecision.kind);
        assertEquals("https://example.org/video", startDecision.videoLink);
        assertEquals(VideoQuality.CUSTOM, startDecision.quality);
        assertEquals("137", startDecision.formatId);
        assertTrue(startDecision.needsAudio);
    }

    @Test
    public void coreRoutesCleanLinkOnlyHostsWithoutRequiringVideoAddon() {
        Settings.saveSiteCleanLinkOnly(context, null, "amazon.com");
        Intent incoming =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(
                                Intent.EXTRA_TEXT,
                                "https://www.amazon.com/dp/B001?tag=aff&qid=123");

        var publicDecision =
                ShareRouter.route(context, ShareRouter.Entry.PUBLIC_SHARE, incoming, false);
        assertEquals(ShareRouter.Decision.Kind.CLEAN_LINK, publicDecision.kind);
        assertEquals("https://www.amazon.com/dp/B001", publicDecision.videoLink);
        assertNull(publicDecision.destination);

        Settings.setFavorite(context, favorite);
        var favoriteDecision =
                ShareRouter.route(
                        context, ShareRouter.Entry.CORE_FAVORITE_SHORTCUT, incoming, false);
        assertEquals(ShareRouter.Decision.Kind.CLEAN_LINK, favoriteDecision.kind);
        assertEquals("https://www.amazon.com/dp/B001", favoriteDecision.videoLink);
        assertEquals(favorite, favoriteDecision.destination);
    }

    @Test
    public void favoriteShortcutRoutesToMatchingSavedFavoriteAndRejectsForgedShortcutId() {
        ComponentName secondary = new ComponentName("example.second", "example.second.Send");
        Settings.setFavorite(context, favorite);
        Settings.addFavorite(context, secondary);
        installAddon(1);

        Intent imageByShortcut =
                new Intent(Intent.ACTION_SEND)
                        .setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, imageUri)
                        .putExtra(
                                FavoriteShortcuts.EXTRA_SHORTCUT_ID,
                                FavoriteShortcuts.shortcutIdFor(secondary));
        var imgDecision =
                ShareRouter.route(
                        context, ShareRouter.Entry.CORE_FAVORITE_SHORTCUT, imageByShortcut, false);
        assertEquals(ShareRouter.Decision.Kind.IMAGE_CONVERSION, imgDecision.kind);
        assertEquals(secondary, imgDecision.destination);

        Intent videoByShortcut =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video")
                        .putExtra(
                                FavoriteShortcuts.EXTRA_SHORTCUT_ID,
                                FavoriteShortcuts.shortcutIdFor(secondary));
        var vidDecision =
                ShareRouter.route(
                        context, ShareRouter.Entry.CORE_FAVORITE_SHORTCUT, videoByShortcut, false);
        assertEquals(ShareRouter.Decision.Kind.ADDON_HANDOFF, vidDecision.kind);
        assertEquals(
                secondary.flattenToString(),
                vidDecision.intent.getStringExtra(VideoAddon.DESTINATION));

        Intent forged =
                new Intent(Intent.ACTION_SEND)
                        .setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, imageUri)
                        .putExtra(
                                FavoriteShortcuts.EXTRA_SHORTCUT_ID,
                                "malicious.app/malicious.Send");
        var forgedDecision =
                ShareRouter.route(
                        context, ShareRouter.Entry.CORE_FAVORITE_SHORTCUT, forged, false);
        assertEquals(favorite, forgedDecision.destination);
    }
}
