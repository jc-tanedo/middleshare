package dev.middleshare;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;

final class Ui {
    static final int INK = R.color.ink;
    static final int MUTED = R.color.muted;
    static final int ACCENT = R.color.accent;

    static int nightMode(Context base) {
        switch (Settings.getTheme(base)) {
            case DARK:
                return AppCompatDelegate.MODE_NIGHT_YES;
            case LIGHT:
                return AppCompatDelegate.MODE_NIGHT_NO;
            case SYSTEM:
            default:
                return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
    }

    static Context themedContext(Context base) {
        Settings.Theme theme = Settings.getTheme(base);
        if (theme == Settings.Theme.SYSTEM) return base;
        android.content.res.Configuration config =
                new android.content.res.Configuration(base.getResources().getConfiguration());
        int night =
                theme == Settings.Theme.DARK
                        ? android.content.res.Configuration.UI_MODE_NIGHT_YES
                        : android.content.res.Configuration.UI_MODE_NIGHT_NO;
        config.uiMode =
                (config.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK) | night;
        return base.createConfigurationContext(config);
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static void layoutSheet(Activity activity) {
        Window window = activity.getWindow();
        window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        int width =
                Math.min(
                        activity.getResources().getDisplayMetrics().widthPixels, dp(activity, 600));
        window.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        window.setWindowAnimations(0);
    }

    static LinearLayout screen(Activity a) {
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(a, 18), dp(a, 24), dp(a, 18), dp(a, 28));
        scroll.addView(content);
        installScreen(a, scroll);
        return content;
    }

    static void installScreen(Activity a, View screen) {
        FrameLayout root = new FrameLayout(a);
        TypedValue floating = new TypedValue();
        a.getTheme().resolveAttribute(android.R.attr.windowIsFloating, floating, true);
        if (floating.data == 0) root.setBackgroundColor(a.getColor(R.color.background));
        root.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        root.setOnApplyWindowInsetsListener(
                (view, insets) -> {
                    if (Build.VERSION.SDK_INT >= 30) {
                        android.graphics.Insets bars =
                                insets.getInsets(
                                        WindowInsets.Type.systemBars()
                                                | WindowInsets.Type.displayCutout());
                        view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                    } else {
                        view.setPadding(
                                insets.getSystemWindowInsetLeft(),
                                insets.getSystemWindowInsetTop(),
                                insets.getSystemWindowInsetRight(),
                                insets.getSystemWindowInsetBottom());
                    }
                    return insets;
                });
        a.setContentView(root);
        root.requestApplyInsets();
    }

    static LinearLayout sectionGroup(
            Activity a, LinearLayout parent, int sectionCardId, int titleRes) {
        TextView header = text(a, a.getString(titleRes), 13, ACCENT, true);
        header.setPadding(dp(a, 6), 0, dp(a, 6), dp(a, 8));
        parent.addView(header);
        LinearLayout card = cardContainer(a, parent, sectionCardId);
        card.setPadding(dp(a, 18), dp(a, 18), dp(a, 18), dp(a, 18));
        return card;
    }

    static LinearLayout card(Activity a, LinearLayout parent) {
        LinearLayout card = cardContainer(a, parent, View.NO_ID);
        card.setPadding(dp(a, 20), dp(a, 20), dp(a, 20), dp(a, 20));
        return card;
    }

    private static LinearLayout cardContainer(Activity a, LinearLayout parent, int cardId) {
        MaterialCardView card = new MaterialCardView(a);
        if (cardId != View.NO_ID) card.setId(cardId);
        card.setRadius(dp(a, 24));
        card.setCardElevation(0f);
        card.setStrokeWidth(Math.max(1, dp(a, 1)));
        card.setStrokeColor(a.getColor(R.color.outline_variant));
        card.setCardBackgroundColor(a.getColor(R.color.surface));
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        card.addView(body, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(a, 16);
        parent.addView(card, params);
        return body;
    }

    static void divider(Activity a, LinearLayout parent) {
        gap(a, parent, 14);
        View line = new View(a);
        line.setBackgroundColor(a.getColor(R.color.outline_variant));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, dp(a, 1)));
        parent.addView(line, params);
        gap(a, parent, 14);
    }

    static TextView actionRow(
            Activity a,
            LinearLayout parent,
            int subtitleId,
            String title,
            String initialSubtitle,
            View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setClickable(true);
        row.setFocusable(true);
        row.setMinimumHeight(dp(a, 52));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(a, 8), dp(a, 10), dp(a, 8), dp(a, 10));
        row.setBackground(
                new RippleDrawable(
                        ColorStateList.valueOf(a.getColor(R.color.ripple)),
                        null,
                        shape(a, R.color.ink, 14)));
        row.addView(text(a, title, 15, INK, true));
        TextView subtitle = text(a, initialSubtitle, 13, MUTED, false);
        if (subtitleId != View.NO_ID) subtitle.setId(subtitleId);
        subtitle.setOnClickListener(onClick);
        row.addView(subtitle);
        row.setOnClickListener(onClick);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return subtitle;
    }

    static MaterialSwitch switchRow(
            Activity a,
            LinearLayout parent,
            int switchId,
            String title,
            String subtitle,
            boolean initialChecked,
            CompoundButton.OnCheckedChangeListener onChecked) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setFocusable(true);
        row.setMinimumHeight(dp(a, 52));
        row.setPadding(dp(a, 8), dp(a, 10), dp(a, 8), dp(a, 10));
        row.setBackground(
                new RippleDrawable(
                        ColorStateList.valueOf(a.getColor(R.color.ripple)),
                        null,
                        shape(a, R.color.ink, 14)));

        LinearLayout labels = new LinearLayout(a);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(text(a, title, 15, INK, true));
        labels.addView(text(a, subtitle, 13, MUTED, false));
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1f);
        labelParams.setMarginEnd(dp(a, 12));
        row.addView(labels, labelParams);

        MaterialSwitch toggle = new MaterialSwitch(a);
        toggle.setId(switchId);
        toggle.setChecked(initialChecked);
        toggle.setContentDescription(title);
        toggle.setOnCheckedChangeListener(onChecked);
        row.addView(toggle);
        row.setOnClickListener(v -> toggle.toggle());
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return toggle;
    }

    static TextView pill(Activity a, CharSequence label, boolean accentTone) {
        TextView view = new TextView(a);
        view.setText(label);
        view.setTextSize(12);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setTextColor(
                a.getColor(accentTone ? R.color.on_accent_container : R.color.muted));
        view.setPadding(dp(a, 12), dp(a, 5), dp(a, 12), dp(a, 5));
        view.setBackground(
                shape(
                        a,
                        accentTone ? R.color.accent_container : R.color.surface_container_high,
                        999));
        return view;
    }

    static MaterialButtonToggleGroup toggleGroup(
            Activity a, int groupId, int[] ids, String[] labels) {
        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(a);
        group.setId(groupId);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        int[][] states = {
            new int[] {android.R.attr.state_checked}, new int[] {}
        };
        ColorStateList fill =
                new ColorStateList(
                        states,
                        new int[] {a.getColor(R.color.accent_container), a.getColor(R.color.surface)});
        ColorStateList textColors =
                new ColorStateList(
                        states,
                        new int[] {a.getColor(R.color.on_accent_container), a.getColor(R.color.ink)});
        for (int i = 0; i < ids.length; i++) {
            MaterialButton option =
                    new MaterialButton(
                            a, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            option.setId(ids[i]);
            option.setText(labels[i]);
            option.setCheckable(true);
            option.setAllCaps(false);
            option.setTextSize(14);
            option.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            option.setMinHeight(dp(a, 44));
            option.setMinimumHeight(dp(a, 44));
            option.setInsetTop(0);
            option.setInsetBottom(0);
            option.setBackgroundTintList(fill);
            option.setTextColor(textColors);
            option.setStrokeColor(ColorStateList.valueOf(a.getColor(R.color.outline)));
            option.setStrokeWidth(Math.max(1, dp(a, 1)));
            group.addView(option, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return group;
    }

    static LinearProgressIndicator progressIndicator(Activity a) {
        LinearProgressIndicator bar = new LinearProgressIndicator(a);
        bar.setIndeterminate(true);
        bar.setIndicatorColor(a.getColor(R.color.accent));
        bar.setTrackColor(a.getColor(R.color.surface_container_highest));
        bar.setTrackThickness(dp(a, 6));
        bar.setTrackCornerRadius(dp(a, 4));
        return bar;
    }

    static MaterialAlertDialogBuilder dialog(Activity a) {
        return new MaterialAlertDialogBuilder(a);
    }

    static Spinner picker(Activity activity, String[] labels, String description) {
        Spinner picker = new Spinner(activity);
        picker.setContentDescription(description);
        picker.setAdapter(
                new ArrayAdapter<>(
                        activity, android.R.layout.simple_spinner_dropdown_item, labels));
        field(activity, picker);
        return picker;
    }

    static Button button(Activity a, int label, boolean primary) {
        return button(a, a.getString(label), primary);
    }

    static Button button(Activity a, String label, boolean primary) {
        MaterialButton button = new MaterialButton(a);
        button.setText(label);
        styleButton(a, button, primary);
        return button;
    }

    static void styleButton(Activity a, MaterialButton button, boolean primary) {
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setMinHeight(dp(a, 52));
        button.setMinimumHeight(dp(a, 52));
        button.setMinWidth(0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setCornerRadius(dp(a, 24));
        button.setElevation(0f);
        button.setStateListAnimator(null);
        button.setPadding(dp(a, 22), dp(a, 12), dp(a, 22), dp(a, 12));
        int[][] states = {new int[] {-android.R.attr.state_enabled}, new int[] {}};
        button.setTextColor(
                new ColorStateList(
                        states,
                        new int[] {
                            a.getColor(R.color.on_disabled),
                            a.getColor(primary ? R.color.on_accent : R.color.on_accent_container)
                        }));
        button.setBackgroundTintList(
                new ColorStateList(
                        states,
                        new int[] {
                            a.getColor(R.color.disabled),
                            a.getColor(primary ? R.color.accent : R.color.accent_container)
                        }));
        button.setRippleColor(ColorStateList.valueOf(a.getColor(R.color.ripple)));
    }

    static GradientDrawable shape(Context context, int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(context.getColor(color));
        shape.setCornerRadius(dp(context, radius));
        return shape;
    }

    static void choice(Activity a, android.widget.RadioButton button) {
        button.setTextColor(a.getColor(INK));
        button.setTextSize(15);
        button.setMinHeight(dp(a, 56));
        button.setPadding(dp(a, 12), dp(a, 10), dp(a, 16), dp(a, 10));
        android.graphics.drawable.StateListDrawable states =
                new android.graphics.drawable.StateListDrawable();
        states.addState(
                new int[] {android.R.attr.state_checked}, shape(a, R.color.accent_container, 20));
        states.addState(new int[] {}, shape(a, R.color.surface_container_low, 20));
        button.setBackground(
                new RippleDrawable(
                        ColorStateList.valueOf(a.getColor(R.color.ripple)),
                        states,
                        shape(a, R.color.ink, 20)));
        android.widget.RadioGroup.LayoutParams params =
                new android.widget.RadioGroup.LayoutParams(-1, -2);
        params.bottomMargin = dp(a, 6);
        button.setLayoutParams(params);
    }

    @android.annotation.SuppressLint("UseCompatLoadingForDrawables")
    static void field(Activity a, View field) {
        field.setMinimumHeight(dp(a, 56));
        field.setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 8));
        Drawable background = shape(a, R.color.surface_container_low, 16);
        if (field instanceof Spinner) {
            LayerDrawable layers =
                    new LayerDrawable(
                            new Drawable[] {background, a.getDrawable(R.drawable.ic_chevron_down)});
            layers.setLayerSize(1, dp(a, 24), dp(a, 24));
            layers.setLayerGravity(1, Gravity.END | Gravity.CENTER_VERTICAL);
            layers.setLayerInset(1, 0, 0, dp(a, 12), 0);
            background = layers;
            field.setPadding(dp(a, 16), dp(a, 8), dp(a, 44), dp(a, 8));
        }
        field.setBackground(
                new RippleDrawable(
                        ColorStateList.valueOf(a.getColor(R.color.ripple)),
                        background,
                        shape(a, R.color.ink, 16)));
    }

    static void heading(Activity a, LinearLayout parent, String title, String subtitle) {
        parent.addView(text(a, title, 20, INK, true));
        gap(a, parent, 4);
        parent.addView(text(a, subtitle, 14, MUTED, false));
        gap(a, parent, 14);
    }

    static void handle(Activity a, LinearLayout parent) {
        View handle = new View(a);
        handle.setBackground(shape(a, R.color.outline, 3));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(a, 36), dp(a, 4));
        params.gravity = Gravity.CENTER_HORIZONTAL;
        params.bottomMargin = dp(a, 20);
        parent.addView(handle, params);
    }

    static TextView text(Activity a, String value, int size, int color, boolean bold) {
        TextView text = new TextView(a);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(a.getColor(color));
        text.setLineSpacing(dp(a, 3), 1);
        if (bold) text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return text;
    }

    static void gap(Activity a, LinearLayout layout, int height) {
        View gap = new View(a);
        layout.addView(gap, new LinearLayout.LayoutParams(1, dp(a, height)));
    }

    static String destinationLabel(Context context, ComponentName component) {
        if (component == null) return "";
        PackageManager pm = context.getPackageManager();
        try {
            CharSequence loaded = pm.getActivityInfo(component, 0).loadLabel(pm);
            if (loaded != null && loaded.length() > 0) return loaded.toString();
        } catch (PackageManager.NameNotFoundException ignored) {
            /* Fall back to component class leaf when target isn't installed in tests. */
        }
        String name = component.getClassName();
        int dot = name.lastIndexOf('.');
        return dot >= 0 && dot + 1 < name.length() ? name.substring(dot + 1) : name;
    }
}
