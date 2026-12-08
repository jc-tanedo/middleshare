package dev.middleshare;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ShareDestinationsTest {
    private Context context;

    @Before
    public void setup() {
        context = RuntimeEnvironment.getApplication();
    }

    private void registerReceiver(
            ComponentName component, String appLabel, String activityLabel) throws Exception {
        var pm = shadowOf(context.getPackageManager());
        ActivityInfo info = pm.addActivityIfNotPresent(component);
        info.exported = true;
        info.enabled = true;
        info.nonLocalizedLabel = activityLabel;
        info.applicationInfo.enabled = true;
        info.applicationInfo.nonLocalizedLabel = appLabel;
        var filter = new android.content.IntentFilter(Intent.ACTION_SEND);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        filter.addDataType("image/png");
        pm.addIntentFilterForActivity(component, filter);
    }

    @Test
    public void catalogReturnsTypedPreLabeledSortedEntriesExcludingMiddleShare() throws Exception {
        ComponentName zeta = new ComponentName("example.zeta", "example.zeta.Send");
        ComponentName alpha = new ComponentName("example.alpha", "example.alpha.Chat");
        ComponentName self = new ComponentName(context, ShareActivity.class);

        registerReceiver(zeta, "Zeta App", "Share");
        registerReceiver(alpha, "Alpha App", "Chat");
        registerReceiver(self, "MiddleShare", "MiddleShare");

        List<ShareDestinations.DestinationEntry> catalog = ShareDestinations.catalog(context);
        assertEquals(2, catalog.size());
        assertEquals(alpha, catalog.get(0).component);
        assertEquals("Alpha App", catalog.get(0).appLabel);
        assertEquals("Chat", catalog.get(0).receiverLabel);
        assertEquals(zeta, catalog.get(1).component);
        assertEquals("Zeta App", catalog.get(1).appLabel);
        assertEquals("Share", catalog.get(1).receiverLabel);
        assertNotNull(catalog.get(0).loadIcon(context.getPackageManager()));
    }
}
