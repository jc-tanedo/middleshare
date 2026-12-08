package dev.middleshare;

import android.app.Activity;
import android.content.ComponentName;
import android.view.View;
import android.widget.Button;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

/** User-owned favorite preference, kept separate from caller-controlled share extras. */
final class FavoritePreferences {
    static void addToSection(Activity activity, LinearLayout section) {
        Ui.heading(
                activity,
                section,
                activity.getString(R.string.favorite_title),
                activity.getString(R.string.favorite_description));
        TextView current = Ui.text(activity, "", 15, Ui.ACCENT, true);
        current.setId(R.id.favorite_status);
        section.addView(current);
        Ui.gap(activity, section, 12);
        Button choose = Ui.button(activity, R.string.favorite_choose, false);
        choose.setId(R.id.favorite_choose);
        section.addView(choose, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(activity, section, 8);
        Button clear = Ui.button(activity, R.string.favorite_clear, false);
        clear.setId(R.id.favorite_clear);
        section.addView(clear, new LinearLayout.LayoutParams(-1, -2));
        Runnable refresh =
                () -> {
                    ComponentName favorite = Settings.getFavorite(activity);
                    current.setText(
                            favorite == null
                                    ? activity.getString(R.string.favorite_none)
                                    : ShareDestinations.label(activity, favorite));
                    clear.setVisibility(favorite == null ? View.GONE : View.VISIBLE);
                };
        refresh.run();
        choose.setOnClickListener(v -> showPicker(activity, refresh));
        clear.setOnClickListener(
                v -> {
                    Settings.setFavorite(activity, null);
                    refresh.run();
                });
    }

    static void showPicker(Activity activity, Runnable changed) {
        var apps = ShareDestinations.catalog(activity);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(
                Ui.dp(activity, 20), Ui.dp(activity, 20), Ui.dp(activity, 20), Ui.dp(activity, 8));
        content.addView(
                Ui.text(activity, activity.getString(R.string.favorite_choose), 22, Ui.INK, true));
        Ui.gap(activity, content, 16);
        GridView grid = new GridView(activity);
        grid.setId(R.id.favorite_grid);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(
                Ui.dp(
                        activity,
                        activity.getResources().getConfiguration().fontScale > 1.2f ? 128 : 96));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(Ui.dp(activity, 8));
        grid.setVerticalSpacing(Ui.dp(activity, 8));
        grid.setClipToPadding(false);
        grid.setAdapter(new FavoriteAppsAdapter(activity, apps));
        int height =
                Math.min(
                        Ui.dp(activity, 480),
                        Math.max(
                                Ui.dp(activity, 96),
                                activity.getResources().getDisplayMetrics().heightPixels
                                        - Ui.dp(activity, 200)));
        if (apps.isEmpty()) {
            content.addView(
                    Ui.text(
                            activity,
                            activity.getString(R.string.favorite_no_apps),
                            16,
                            Ui.MUTED,
                            false));
        } else {
            content.addView(grid, new LinearLayout.LayoutParams(-1, height));
        }
        AlertDialog shown =
                Ui.dialog(activity).setView(content).setNegativeButton(R.string.cancel, null).create();
        grid.setOnItemClickListener(
                (parent, view, which, id) -> {
                    var entry = apps.get(which);
                    if (!entry.isStillAllowed(activity)) return;
                    Settings.setFavorite(activity, entry.component);
                    changed.run();
                    shown.dismiss();
                });
        shown.show();
        if (shown.getWindow() != null) {
            shown.getWindow()
                    .setLayout(
                            Math.min(
                                    activity.getResources().getDisplayMetrics().widthPixels
                                            - Ui.dp(activity, 32),
                                    Ui.dp(activity, 720)),
                            -2);
        }
    }
}
