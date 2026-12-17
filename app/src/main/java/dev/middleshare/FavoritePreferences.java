package dev.middleshare;

import android.app.Activity;
import android.content.ComponentName;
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
        TextView current = Ui.pill(activity, "", Ui.Tone.NEUTRAL, 0);
        current.setId(R.id.favorite_status);
        section.addView(current, new LinearLayout.LayoutParams(-2, -2));
        Ui.gap(activity, section, 8);

        LinearLayout list = new LinearLayout(activity);
        list.setId(R.id.favorites_list);
        list.setOrientation(LinearLayout.VERTICAL);
        section.addView(list);

        Ui.gap(activity, section, 10);
        Button choose =
                Ui.button(
                        activity,
                        R.string.favorite_choose,
                        Ui.ButtonStyle.OUTLINED,
                        R.drawable.ic_star);
        choose.setId(R.id.favorite_choose);
        section.addView(choose, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(activity, section, 8);
        Button add =
                Ui.button(
                        activity,
                        R.string.favorite_add,
                        Ui.ButtonStyle.OUTLINED,
                        R.drawable.ic_share);
        add.setId(R.id.favorite_add);
        section.addView(add, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(activity, section, 4);
        Button clear =
                Ui.button(
                        activity,
                        R.string.favorite_clear,
                        Ui.ButtonStyle.ERROR_TEXT,
                        R.drawable.ic_delete);
        clear.setId(R.id.favorite_clear);
        section.addView(clear, new LinearLayout.LayoutParams(-1, -2));

        Runnable[] refreshRef = new Runnable[1];
        refreshRef[0] =
                () -> {
                    List<ComponentName> favorites = Settings.getFavorites(activity);
                    ComponentName primary = favorites.isEmpty() ? null : favorites.get(0);
                    if (primary == null) {
                        Ui.stylePill(
                                activity,
                                current,
                                activity.getString(R.string.favorite_none),
                                Ui.Tone.NEUTRAL,
                                0);
                    } else {
                        Ui.stylePill(
                                activity,
                                current,
                                ShareDestinations.label(activity, primary),
                                Ui.Tone.ACCENT,
                                R.drawable.ic_star);
                    }
                    list.removeAllViews();
                    for (ComponentName target : favorites) {
                        String label = ShareDestinations.label(activity, target);
                        Ui.actionRow(
                                activity,
                                list,
                                View.NO_ID,
                                activity.getString(R.string.favorite_profile_row, label),
                                FavoriteProfile.summary(activity, target),
                                v -> FavoriteProfile.edit(activity, target, refreshRef[0]));
                        if (!target.equals(primary)) {
                            Button remove =
                                    Ui.button(
                                            activity,
                                            R.string.remove,
                                            Ui.ButtonStyle.ERROR_TEXT,
                                            R.drawable.ic_delete);
                            remove.setContentDescription(
                                    activity.getString(R.string.favorite_remove_cd, label));
                            remove.setOnClickListener(
                                    v -> {
                                        Settings.removeFavorite(activity, target);
                                        FavoriteShortcuts.sync(activity);
                                        refreshRef[0].run();
                                    });
                            list.addView(remove, new LinearLayout.LayoutParams(-2, -2));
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
                Ui.dp(activity, 16), Ui.dp(activity, 12), Ui.dp(activity, 16), Ui.dp(activity, 4));
        GridView grid = new GridView(activity);
        grid.setId(R.id.favorite_grid);
        grid.setNumColumns(GridView.AUTO_FIT);
        int colWidthDp = activity.getResources().getConfiguration().fontScale > 1.2f ? 128 : 96;
        grid.setColumnWidth(Ui.dp(activity, colWidthDp));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(Ui.dp(activity, 8));
        grid.setVerticalSpacing(Ui.dp(activity, 8));
        grid.setClipToPadding(false);
        grid.setAdapter(new FavoriteAppsAdapter(activity, apps));
        var metrics = activity.getResources().getDisplayMetrics();
        int maxHeight =
                Math.min(
                        Ui.dp(activity, 480),
                        Math.max(Ui.dp(activity, 96), metrics.heightPixels - Ui.dp(activity, 200)));
        int innerWidthDp =
                Math.max(120, Math.min(Math.round(metrics.widthPixels / metrics.density) - 128, 640));
        int cols = Math.max(1, innerWidthDp / (colWidthDp + 8));
        int rows = Math.max(1, (apps.size() + cols - 1) / cols);
        int contentHeight =
                rows * Ui.dp(activity, 136) + Math.max(0, rows - 1) * Ui.dp(activity, 8);
        int height = Math.min(maxHeight, Math.max(Ui.dp(activity, 120), contentHeight));
        if (apps.isEmpty()) {
            Ui.callout(
                    activity,
                    content,
                    View.NO_ID,
                    R.drawable.ic_info,
                    null,
                    activity.getString(R.string.favorite_no_apps),
                    Ui.Tone.NEUTRAL);
        } else {
            content.addView(grid, new LinearLayout.LayoutParams(-1, height));
        }
        AlertDialog shown =
                Ui.dialog(activity, R.drawable.ic_star)
                        .setTitle(append ? R.string.favorite_add : R.string.favorite_choose)
                        .setView(content)
                        .setNegativeButton(R.string.cancel, null)
                        .create();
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
