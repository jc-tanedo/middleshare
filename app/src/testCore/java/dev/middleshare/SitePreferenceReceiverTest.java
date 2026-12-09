package dev.middleshare;

import static org.junit.Assert.*;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SitePreferenceReceiverTest {
    private Context context;

    @Before
    public void setup() {
        context = RuntimeEnvironment.getApplication();
        for (String host : Settings.videoQualityHosts(context)) {
            Settings.clearVideoQuality(context, host);
        }
    }

    @Test
    public void receiverIsProtectedBySignaturePermissionInManifest() throws Exception {
        PackageManager pm = context.getPackageManager();
        var info =
                pm.getReceiverInfo(new ComponentName(context, SitePreferenceReceiver.class), 0);
        assertTrue(info.exported);
        assertEquals(ShareIdentity.FAVORITE_PERMISSION, info.permission);
        PermissionInfo perm = pm.getPermissionInfo(ShareIdentity.FAVORITE_PERMISSION, 0);
        assertEquals(
                PermissionInfo.PROTECTION_SIGNATURE,
                perm.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE);
    }

    @Test
    public void onReceiveSavesQualityAndCleanLinkOnlyAndIgnoresInvalidInputs() {
        SitePreferenceReceiver receiver = new SitePreferenceReceiver();

        receiver.onReceive(
                context, SitePreferenceReceiver.saveQualityIntent("example.org", VideoQuality.MOBILE));
        assertEquals(VideoQuality.MOBILE, Settings.getVideoQuality(context, "example.org"));
        assertFalse(Settings.isCleanLinkOnly(context, "example.org"));

        receiver.onReceive(
                context, SitePreferenceReceiver.saveCleanLinkIntent("m.facebook.com"));
        assertTrue(Settings.isCleanLinkOnly(context, "facebook.com"));

        receiver.onReceive(
                context, SitePreferenceReceiver.saveQualityIntent("not a host", VideoQuality.MOBILE));
        receiver.onReceive(
                context, SitePreferenceReceiver.saveQualityIntent("bad.org", VideoQuality.CUSTOM));
        receiver.onReceive(context, new android.content.Intent("wrong.action"));

        assertFalse(Settings.videoQualityHosts(context).contains("bad.org"));
        assertFalse(Settings.videoQualityHosts(context).contains("not a host"));
    }
}
