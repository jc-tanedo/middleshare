package dev.middleshare;

import android.app.Activity;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Small recycled grid rendering pre-labeled DestinationEntry items with lazy icons. */
final class FavoriteAppsAdapter extends BaseAdapter {
    private final Activity activity;
    private final List<ShareDestinations.DestinationEntry> entries;

    FavoriteAppsAdapter(Activity activity, List<ShareDestinations.DestinationEntry> entries) {
        this.activity = activity;
        this.entries = entries;
    }

    @Override
    public int getCount() {
        return entries.size();
    }

    @Override
    public ShareDestinations.DestinationEntry getItem(int position) {
        return entries.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View recycled, ViewGroup parent) {
        Cell cell = recycled instanceof Cell ? (Cell) recycled : new Cell(activity);
        ShareDestinations.DestinationEntry entry = entries.get(position);
        cell.icon.setImageDrawable(entry.loadIcon(activity.getPackageManager()));
        cell.title.setText(entry.receiverLabel);
        cell.subtitle.setText(entry.appLabel);
        cell.setContentDescription(entry.appLabel + ", " + entry.receiverLabel);
        return cell;
    }

    private static final class Cell extends LinearLayout {
        final ImageView icon;
        final TextView title;
        final TextView subtitle;

        Cell(Activity activity) {
            super(activity);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setPadding(
                    Ui.dp(activity, 8),
                    Ui.dp(activity, 12),
                    Ui.dp(activity, 8),
                    Ui.dp(activity, 12));
            setBackground(
                    new RippleDrawable(
                            Ui.rippleColor(activity),
                            Ui.outlinedShape(
                                    activity,
                                    com.google.android.material.R.attr.colorSurface,
                                    com.google.android.material.R.attr.colorOutlineVariant,
                                    1,
                                    16),
                            Ui.shapeAttr(activity, Ui.INK, 16)));
            icon = new ImageView(activity);
            icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(icon, new LayoutParams(Ui.dp(activity, 44), Ui.dp(activity, 44)));
            Ui.gap(activity, this, 8);
            title = Ui.text(activity, "", Ui.Type.LABEL_MEDIUM, Ui.INK);
            title.setGravity(Gravity.CENTER);
            title.setMinLines(2);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            addView(title, new LayoutParams(-1, -2));
            subtitle = Ui.text(activity, "", Ui.Type.BODY_SMALL, Ui.MUTED);
            subtitle.setGravity(Gravity.CENTER);
            subtitle.setMinLines(1);
            subtitle.setMaxLines(1);
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            addView(subtitle, new LayoutParams(-1, -2));
        }
    }
}
