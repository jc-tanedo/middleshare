package dev.middleshare;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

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
public class MaterialSheetAndDialogTest {
    private Context app;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        Settings.setTheme(app, Settings.Theme.LIGHT);
        Settings.setDynamicColor(app, false);
    }

    @Test
    public void shareSheetKeepsDragHandleAndShowsTonalCalloutsOnErrorAndMissingAddon() {
        Intent errorIntent = new Intent(app, ShareActivity.class);
        try (var errorController = Robolectric.buildActivity(ShareActivity.class, errorIntent).setup()) {
            ShareActivity activity = errorController.get();
            View handle = activity.findViewById(R.id.sheet_drag_handle);
            assertNotNull(handle);
            assertEquals(View.VISIBLE, handle.getVisibility());

            MaterialCardView callout = activity.findViewById(R.id.sheet_callout);
            assertNotNull(callout);
            assertEquals(View.VISIBLE, callout.getVisibility());
            assertEquals(
                    MaterialColors.getColor(
                            activity, com.google.android.material.R.attr.colorErrorContainer, 0),
                    callout.getCardBackgroundColor().getDefaultColor());
        }

        Intent addonIntent =
                new Intent(app, ShareActivity.class)
                        .setAction(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.org/video");
        try (var addonController = Robolectric.buildActivity(ShareActivity.class, addonIntent).setup()) {
            ShareActivity activity = addonController.get();
            View handle = activity.findViewById(R.id.sheet_drag_handle);
            assertNotNull(handle);
            assertEquals(View.VISIBLE, handle.getVisibility());

            MaterialCardView callout = activity.findViewById(R.id.sheet_callout);
            assertNotNull(callout);
            assertEquals(View.VISIBLE, callout.getVisibility());
            assertEquals(
                    MaterialColors.getColor(
                            activity, com.google.android.material.R.attr.colorPrimaryContainer, 0),
                    callout.getCardBackgroundColor().getDefaultColor());

            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            if (dialog != null && dialog.isShowing()) dialog.dismiss();
        }
    }

    @Test
    public void pasteLinkDialogUsesMaterialTextInputLayoutAndClearsErrorsOnEdit() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            activity.findViewById(R.id.paste_link).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(dialog);

            TextInputLayout layout = dialog.findViewById(R.id.paste_link_layout);
            assertNotNull(layout);
            EditText input = dialog.findViewById(R.id.paste_link_input);
            assertTrue(input instanceof TextInputEditText);

            input.setText("not a link");
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            assertNotNull(layout.getError());
            assertNotNull(input.getError());

            input.setText("https://example.org/video");
            assertNull(layout.getError());
            assertNull(input.getError());
            dialog.dismiss();
        }
    }

    @Test
    public void sitePreferencesDialogUsesMaterialTextInputLayoutAndStyledDropdown() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            activity.findViewById(R.id.site_overrides_row).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            ((AlertDialog) ShadowDialog.getLatestDialog())
                    .getButton(DialogInterface.BUTTON_POSITIVE)
                    .performClick();
            shadowOf(Looper.getMainLooper()).idle();

            AlertDialog editor = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(editor);
            TextInputLayout domainLayout = editor.findViewById(R.id.video_domain_layout);
            assertNotNull(domainLayout);
            EditText domainInput = editor.findViewById(R.id.video_domain);
            assertTrue(domainInput instanceof TextInputEditText);

            editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            assertNotNull(domainLayout.getError());
            assertNotNull(domainInput.getError());

            Spinner quality = editor.findViewById(R.id.video_domain_quality);
            assertNotNull(quality);
            View dropdownItem = quality.getAdapter().getDropDownView(0, null, quality);
            assertTrue(dropdownItem instanceof TextView);
            assertTrue(dropdownItem.getMinimumHeight() >= Ui.dp(activity, 48));
            assertNotNull(quality.getPopupBackground());
            editor.dismiss();
        }
    }

    @Test
    public void favoritePickerUsesOfficialDialogTitleAndPreservesGridCellStructure() {
        var pm = shadowOf(app.getPackageManager());
        android.content.ComponentName target =
                new android.content.ComponentName("example.favorite", "example.favorite.Send");
        ActivityInfo info = pm.addActivityIfNotPresent(target);
        info.enabled = true;
        info.exported = true;
        info.nonLocalizedLabel = "Favorite receiver";
        info.applicationInfo.enabled = true;
        var filter = new android.content.IntentFilter(Intent.ACTION_SEND);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        try {
            filter.addDataType("image/png");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        pm.addIntentFilterForActivity(target, filter);

        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            activity.findViewById(R.id.favorite_choose).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(dialog);

            TextView dialogTitle = dialog.findViewById(androidx.appcompat.R.id.alertTitle);
            assertNotNull(dialogTitle);
            assertFalse(dialogTitle.getText().toString().isEmpty());

            GridView grid = dialog.findViewById(R.id.favorite_grid);
            assertNotNull(grid);
            android.view.ViewGroup cell =
                    (android.view.ViewGroup) grid.getAdapter().getView(0, null, grid);
            assertTrue(cell.getChildAt(0) instanceof ImageView);
            dialog.dismiss();
        }
    }
}
