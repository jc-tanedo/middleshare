package dev.middleshare;

import android.app.Activity;
import android.content.ComponentName;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.util.List;

/** User-owned favorite preferences and Direct Share shortcuts, isolated from caller extras. */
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
        Ui.gap(activity, section, 8);

        LinearLayout list = new LinearLayout(activity);
        list.setId(R.id.favorites_list);
        list.setOrientation(LinearLayout.VERTICAL);
        section.addView(list);

        Ui.gap(activity, section, 8);
        Button choose = Ui.button(activity, R.string.favorite_choose, false);
        choose.setId(R.id.favorite_choose);
        section.addView(choose, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(activity, section, 8);
        Button add = Ui.button(activity, R.string.favorite_add, false);
        add.setId(R.id.favorite_add);
        section.addView(add, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(activity, section, 8);
        Button clear = Ui.button(activity, R.string.favorite_clear, false);
        clear.setId(R.id.favorite_clear);
        section.addView(clear, new LinearLayout.LayoutParams(-1, -2));

        Runnable[] refreshRef = new Runnable[1];
        refreshRef[0] =
                () -> {
                    List<ComponentName> favorites = Settings.getFavorites(activity);
                    ComponentName primary = favorites.isEmpty() ? null : favorites.get(0);
                    current.setText(
                            primary == null
                                    ? activity.getString(R.string.favorite_none)
                                    : ShareDestinations.label(activity, primary));
                    list.removeAllViews();
                    if (favorites.size() > 1) {
                        for (int i = 1; i < favorites.size(); i++) {
                            ComponentName target = favorites.get(i);
                            LinearLayout row = new LinearLayout(activity);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            String label = ShareDestinations.label(activity, target);
                            row.addView(
                                    Ui.text(activity, label, 13, Ui.MUTED, false),
                                    new LinearLayout.LayoutParams(0, -2, 1f));
                            Button remove = Ui.button(activity, R.string.remove, false);
                            remove.setContentDescription(
                                    activity.getString(R.string.favorite_remove_cd, label));
                            remove.setOnClickListener(
                                    v -> {
                                        Settings.removeFavorite(activity, target);
                                        FavoriteShortcuts.sync(activity);
                                        refreshRef[0].run();
                                    });
                            row.addView(remove);
                            list.addView(row);
                        }
                    }
                    add.setVisibility(
                            !favorites.isEmpty() && favorites.size() < Settings.MAX_FAVORITES
                                    ? View.VISIBLE
                                    : View.GONE);
                    clear.setVisibility(favorites.isEmpty() ? View.GONE : View.VISIBLE);
                };
        refreshRef[0].run();
        choose.setOnClickListener(v -> showPicker(activity, false, refreshRef[0]));
        add.setOnClickListener(v -> showPicker(activity, true, refreshRef[0]));
        clear.setOnClickListener(
                v -> {
                    Settings.setFavorite(activity, null);
                    FavoriteShortcuts.sync(activity);
                    refreshRef[0].run();
                });
    }

    static void showPicker(Activity activity, Runnable changed) {
        showPicker(activity, false, changed);
    }

    static void showPicker(Activity activity, boolean append, Runnable changed) {
        var apps = ShareDestinations.catalog(activity);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(
                Ui.dp(activity, 20), Ui.dp(activity, 20), Ui.dp(activity, 20), Ui.dp(activity, 8));
        content.addView(
                Ui.text(
                        activity,
                        activity.getString(append ? R.string.favorite_add : R.string.favorite_choose),
                        22,
                        Ui.INK,
                        true));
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
                    if (append) Settings.addFavorite(activity, entry.component);
                    else Settings.setFavorite(activity, entry.component);
                    FavoriteShortcuts.sync(activity);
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
