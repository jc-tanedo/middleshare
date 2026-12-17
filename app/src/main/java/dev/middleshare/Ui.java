package dev.middleshare;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.TextViewCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;

final class Ui {
    static final int INK = com.google.android.material.R.attr.colorOnSurface;
    static final int MUTED = com.google.android.material.R.attr.colorOnSurfaceVariant;
    static final int ACCENT = com.google.android.material.R.attr.colorPrimary;
    static final int ERROR = com.google.android.material.R.attr.colorError;

    enum Type {
        HEADLINE_SMALL(com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall),
        TITLE_LARGE(com.google.android.material.R.style.TextAppearance_Material3_TitleLarge),
        TITLE_MEDIUM(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium),
        TITLE_SMALL(com.google.android.material.R.style.TextAppearance_Material3_TitleSmall),
        BODY_LARGE(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge),
        BODY_MEDIUM(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium),
        BODY_SMALL(com.google.android.material.R.style.TextAppearance_Material3_BodySmall),
        LABEL_LARGE(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge),
        LABEL_MEDIUM(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium),
        LABEL_SMALL(com.google.android.material.R.style.TextAppearance_Material3_LabelSmall);

        final int styleRes;

        Type(int styleRes) {
            this.styleRes = styleRes;
        }
    }

    enum Tone {
        INFO,
        ACCENT,
        ERROR,
        NEUTRAL
    }

    enum ButtonStyle {
        FILLED,
        TONAL,
        OUTLINED,
        TEXT,
        ERROR_TEXT
    }

    static final class Callout {
        final MaterialCardView card;
        final ImageView icon;
        final TextView title;
        final TextView body;

        Callout(MaterialCardView card, ImageView icon, TextView title, TextView body) {
            this.card = card;
            this.icon = icon;
            this.title = title;
            this.body = body;
        }

        void set(
                Activity a,
                Tone tone,
                int iconRes,
                CharSequence titleText,
                CharSequence bodyText) {
            int bgAttr;
            int titleAttr;
            int bodyAttr;
            int iconAttr;
            int strokeDp = 0;
            switch (tone) {
                case ACCENT:
                    bgAttr = com.google.android.material.R.attr.colorPrimaryContainer;
                    titleAttr = com.google.android.material.R.attr.colorOnPrimaryContainer;
                    bodyAttr = titleAttr;
                    iconAttr = titleAttr;
                    break;
                case INFO:
                    bgAttr = com.google.android.material.R.attr.colorSecondaryContainer;
                    titleAttr = com.google.android.material.R.attr.colorOnSecondaryContainer;
                    bodyAttr = titleAttr;
                    iconAttr = titleAttr;
                    break;
                case ERROR:
                    bgAttr = com.google.android.material.R.attr.colorErrorContainer;
                    titleAttr = com.google.android.material.R.attr.colorOnErrorContainer;
                    bodyAttr = titleAttr;
                    iconAttr = ERROR;
                    break;
                case NEUTRAL:
                default:
                    bgAttr = com.google.android.material.R.attr.colorSurfaceContainerHigh;
                    titleAttr = INK;
                    bodyAttr = MUTED;
                    iconAttr = MUTED;
                    strokeDp = 1;
                    break;
            }
            card.setCardBackgroundColor(color(a, bgAttr));
            if (strokeDp > 0) {
                card.setStrokeWidth(Math.max(1, dp(a, strokeDp)));
                card.setStrokeColor(color(a, com.google.android.material.R.attr.colorOutlineVariant));
            } else {
                card.setStrokeWidth(0);
            }
            if (iconRes != 0) {
                icon.setImageDrawable(tintedIcon(a, iconRes, iconAttr));
                icon.setVisibility(View.VISIBLE);
            } else {
                icon.setVisibility(View.GONE);
            }
            boolean hasTitle = titleText != null && titleText.length() > 0;
            boolean hasBody = bodyText != null && bodyText.length() > 0;
            boolean twoLines = hasTitle && hasBody;
            LinearLayout row = (LinearLayout) card.getChildAt(0);
            row.setGravity(twoLines ? Gravity.TOP : Gravity.CENTER_VERTICAL);
            ((ViewGroup.MarginLayoutParams) icon.getLayoutParams()).topMargin =
                    twoLines ? dp(a, 2) : 0;
            title.setText(titleText);
            title.setTextColor(color(a, titleAttr));
            title.setVisibility(hasTitle ? View.VISIBLE : View.GONE);
            body.setText(bodyText);
            body.setTextColor(color(a, bodyAttr));
            body.setVisibility(hasBody ? View.VISIBLE : View.GONE);
            ((ViewGroup.MarginLayoutParams) body.getLayoutParams()).topMargin =
                    twoLines ? dp(a, 2) : 0;
        }
    }

    static final class M3EditText extends TextInputEditText {
        M3EditText(Context context) {
            super(context);
        }

        @Override
        public CharSequence getError() {
            CharSequence error = super.getError();
            if (error != null) return error;
            TextInputLayout layout = parentLayout();
            return layout != null ? layout.getError() : null;
        }

        @Override
        public void setError(CharSequence error) {
            TextInputLayout layout = parentLayout();
            if (layout != null) layout.setError(error);
            else super.setError(error);
        }

        private TextInputLayout parentLayout() {
            ViewParent parent = getParent();
            if (parent instanceof View) {
                ViewParent grandParent = parent.getParent();
                if (grandParent instanceof TextInputLayout) return (TextInputLayout) grandParent;
            }
            return null;
        }
    }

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

    static boolean isNight(Context context) {
        return (context.getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    static Context themedContext(Context base) {
        Settings.Theme theme = Settings.getTheme(base);
        if (theme == Settings.Theme.SYSTEM) return base;
        Configuration config = new Configuration(base.getResources().getConfiguration());
        int night =
                theme == Settings.Theme.DARK
                        ? Configuration.UI_MODE_NIGHT_YES
                        : Configuration.UI_MODE_NIGHT_NO;
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | night;
        return base.createConfigurationContext(config);
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static int color(Context context, int attr) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(attr, value, true)) {
            if (value.resourceId != 0) return context.getColor(value.resourceId);
            if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT
                    && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return value.data;
            }
        }
        return MaterialColors.getColor(context, attr, 0);
    }

    static ColorStateList rippleColor(Context context) {
        return ColorStateList.valueOf(ColorUtils.setAlphaComponent(color(context, ACCENT), 38));
    }

    static Drawable tintedIcon(Context context, int drawableRes, int colorAttr) {
        Drawable drawable = ContextCompat.getDrawable(context, drawableRes);
        if (drawable == null) return null;
        Drawable wrapped = DrawableCompat.wrap(drawable.mutate());
        DrawableCompat.setTint(wrapped, color(context, colorAttr));
        return wrapped;
    }

    static void layoutSheet(Activity activity) {
        Window window = activity.getWindow();
        window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        int width =
                Math.min(
                        activity.getResources().getDisplayMetrics().widthPixels, dp(activity, 600));
        window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        window.setWindowAnimations(R.style.ShareSheetAnimation);
        window.setDimAmount(0.32f);
    }

    static LinearLayout screen(Activity a) {
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        int baseL = dp(a, 16);
        int baseT = dp(a, 20);
        int baseR = dp(a, 16);
        int baseB = dp(a, 28);
        content.setPadding(baseL, baseT, baseR, baseB);
        scroll.addView(content, new ViewGroup.LayoutParams(-1, -2));

        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(color(a, android.R.attr.colorBackground));
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (view, insets) -> {
                    Insets bars =
                            insets.getInsets(
                                    WindowInsetsCompat.Type.systemBars()
                                            | WindowInsetsCompat.Type.displayCutout());
                    content.setPadding(
                            baseL + bars.left,
                            baseT + bars.top,
                            baseR + bars.right,
                            baseB + bars.bottom);
                    return insets;
                });
        a.setContentView(root);
        ViewCompat.requestApplyInsets(root);
        return content;
    }

    static LinearLayout sheetScreen(Activity a) {
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        int baseL = dp(a, 20);
        int baseT = dp(a, 6);
        int baseR = dp(a, 20);
        int baseB = dp(a, 24);
        content.setPadding(baseL, baseT, baseR, baseB);
        scroll.addView(content, new ViewGroup.LayoutParams(-1, -2));

        FrameLayout root = new FrameLayout(a);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (view, insets) -> {
                    Insets bars =
                            insets.getInsets(
                                    WindowInsetsCompat.Type.navigationBars()
                                            | WindowInsetsCompat.Type.ime());
                    content.setPadding(
                            baseL + bars.left, baseT, baseR + bars.right, baseB + bars.bottom);
                    return insets;
                });
        a.setContentView(root);
        ViewCompat.requestApplyInsets(root);
        return content;
    }

    static void toolbarScreen(Activity a, String title, View content, Runnable onBack) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(color(a, android.R.attr.colorBackground));

        LinearLayout headerBar = new LinearLayout(a);
        headerBar.setOrientation(LinearLayout.VERTICAL);
        headerBar.setBackgroundColor(color(a, com.google.android.material.R.attr.colorSurface));

        MaterialToolbar toolbar = new MaterialToolbar(a);
        toolbar.setId(R.id.top_app_bar);
        toolbar.setTitle(title);
        toolbar.setTitleTextAppearance(a, Type.TITLE_LARGE.styleRes);
        toolbar.setTitleTextColor(color(a, INK));
        toolbar.setMinimumHeight(dp(a, 64));
        toolbar.setNavigationIcon(tintedIcon(a, R.drawable.ic_arrow_back, INK));
        toolbar.setNavigationContentDescription(R.string.back);
        toolbar.setNavigationOnClickListener(v -> onBack.run());
        headerBar.addView(toolbar, new LinearLayout.LayoutParams(-1, -2));

        MaterialDivider appBarDivider = new MaterialDivider(a);
        appBarDivider.setDividerColor(
                color(a, com.google.android.material.R.attr.colorOutlineVariant));
        headerBar.addView(appBarDivider, new LinearLayout.LayoutParams(-1, Math.max(1, dp(a, 1))));

        root.addView(headerBar, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(-1, 0, 1f);
        root.addView(content, contentParams);

        int baseL = content.getPaddingLeft();
        int baseT = content.getPaddingTop();
        int baseR = content.getPaddingRight();
        int baseB = content.getPaddingBottom();
        if (content instanceof ViewGroup) {
            ((ViewGroup) content).setClipToPadding(false);
        }
        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (view, insets) -> {
                    Insets bars =
                            insets.getInsets(
                                    WindowInsetsCompat.Type.systemBars()
                                            | WindowInsetsCompat.Type.displayCutout());
                    headerBar.setPadding(bars.left, bars.top, bars.right, 0);
                    content.setPadding(
                            baseL + bars.left, baseT, baseR + bars.right, baseB + bars.bottom);
                    return insets;
                });
        a.setContentView(root);
        ViewCompat.requestApplyInsets(root);
    }

    @SuppressLint("ClickableViewAccessibility")
    static View dragHandle(Activity a, LinearLayout parent, Runnable onDismiss) {
        FrameLayout container = new FrameLayout(a);
        container.setId(R.id.sheet_drag_handle);
        container.setContentDescription(a.getString(R.string.sheet_drag_handle_cd));
        container.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);

        View pill = new View(a);
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(ColorUtils.setAlphaComponent(color(a, MUTED), 102));
        pillBg.setCornerRadius(dp(a, 2));
        pill.setBackground(pillBg);
        container.addView(pill, new FrameLayout.LayoutParams(dp(a, 32), dp(a, 4), Gravity.CENTER));

        final float[] downY = new float[1];
        container.setOnTouchListener(
                (v, event) -> {
                    View decor = a.getWindow().getDecorView();
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downY[0] = event.getRawY();
                            decor.animate().cancel();
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            float dy = Math.max(0f, event.getRawY() - downY[0]);
                            decor.setTranslationY(dy);
                            return true;
                        case MotionEvent.ACTION_UP:
                            float delta = event.getRawY() - downY[0];
                            if (delta > dp(a, 72)) {
                                onDismiss.run();
                            } else {
                                decor.animate().translationY(0f).setDuration(180).start();
                            }
                            return true;
                        case MotionEvent.ACTION_CANCEL:
                            decor.animate().translationY(0f).setDuration(180).start();
                            return true;
                        default:
                            return false;
                    }
                });

        parent.addView(container, new LinearLayout.LayoutParams(-1, dp(a, 40)));
        return container;
    }

    static LinearLayout sectionGroup(
            Activity a, LinearLayout parent, int sectionCardId, int titleRes) {
        TextView header = text(a, a.getString(titleRes), Type.TITLE_SMALL, ACCENT);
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
        card.setRadius(dp(a, 20));
        card.setCardElevation(0f);
        card.setStrokeWidth(Math.max(1, dp(a, 1)));
        card.setStrokeColor(color(a, com.google.android.material.R.attr.colorOutlineVariant));
        card.setCardBackgroundColor(color(a, com.google.android.material.R.attr.colorSurface));
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        card.addView(body, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(a, 16);
        parent.addView(card, params);
        return body;
    }

    static Callout callout(
            Activity a,
            LinearLayout parent,
            int cardId,
            int iconRes,
            CharSequence titleText,
            CharSequence bodyText,
            Tone tone) {
        MaterialCardView card = new MaterialCardView(a);
        if (cardId != View.NO_ID) card.setId(cardId);
        card.setRadius(dp(a, 16));
        card.setCardElevation(0f);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 14));

        ImageView icon = new ImageView(a);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconParams =
                new LinearLayout.LayoutParams(dp(a, 20), dp(a, 20));
        iconParams.setMarginEnd(dp(a, 12));
        iconParams.topMargin = dp(a, 2);
        row.addView(icon, iconParams);

        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(a, "", Type.TITLE_SMALL, INK);
        column.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView body = text(a, "", Type.BODY_MEDIUM, MUTED);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(-1, -2);
        column.addView(body, bodyParams);
        row.addView(column, new LinearLayout.LayoutParams(0, -2, 1f));

        card.addView(row, new FrameLayout.LayoutParams(-1, -2));
        parent.addView(card, new LinearLayout.LayoutParams(-1, -2));

        Callout callout = new Callout(card, icon, title, body);
        callout.set(a, tone, iconRes, titleText, bodyText);
        return callout;
    }

    static void divider(Activity a, LinearLayout parent) {
        gap(a, parent, 12);
        MaterialDivider line = new MaterialDivider(a);
        line.setDividerColor(color(a, com.google.android.material.R.attr.colorOutlineVariant));
        parent.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(a, 1))));
        gap(a, parent, 12);
    }

    static TextView actionRow(
            Activity a,
            LinearLayout parent,
            int subtitleId,
            String title,
            String initialSubtitle,
            View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClickable(true);
        row.setFocusable(true);
        row.setMinimumHeight(dp(a, 56));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(a, 8), dp(a, 10), dp(a, 8), dp(a, 10));
        row.setBackground(
                new RippleDrawable(
                        rippleColor(a), null, shapeAttr(a, INK, 12)));

        LinearLayout labels = new LinearLayout(a);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(text(a, title, Type.TITLE_MEDIUM, INK));
        TextView subtitle = text(a, initialSubtitle, Type.BODY_MEDIUM, MUTED);
        if (subtitleId != View.NO_ID) subtitle.setId(subtitleId);
        subtitle.setOnClickListener(onClick);
        subtitle.setClickable(false);
        labels.addView(subtitle);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1f);
        labelParams.setMarginEnd(dp(a, 12));
        row.addView(labels, labelParams);

        ImageView chevron = new ImageView(a);
        chevron.setImageDrawable(tintedIcon(a, R.drawable.ic_chevron_right, MUTED));
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(chevron, new LinearLayout.LayoutParams(dp(a, 20), dp(a, 20)));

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
        row.setMinimumHeight(dp(a, 56));
        row.setPadding(dp(a, 8), dp(a, 10), dp(a, 8), dp(a, 10));
        row.setBackground(new RippleDrawable(rippleColor(a), null, shapeAttr(a, INK, 12)));

        LinearLayout labels = new LinearLayout(a);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(text(a, title, Type.TITLE_MEDIUM, INK));
        if (subtitle != null && !subtitle.isEmpty()) {
            labels.addView(text(a, subtitle, Type.BODY_MEDIUM, MUTED));
        }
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

    static TextView pill(Activity a, CharSequence label, Tone tone, int iconRes) {
        TextView view = text(a, label, Type.LABEL_MEDIUM, MUTED);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(dp(a, 12), dp(a, 6), dp(a, 12), dp(a, 6));
        stylePill(a, view, label, tone, iconRes);
        return view;
    }

    static void stylePill(
            Activity a, TextView view, CharSequence label, Tone tone, int iconRes) {
        int bgAttr;
        int fgAttr;
        switch (tone) {
            case ACCENT:
                bgAttr = com.google.android.material.R.attr.colorPrimaryContainer;
                fgAttr = com.google.android.material.R.attr.colorOnPrimaryContainer;
                break;
            case INFO:
                bgAttr = com.google.android.material.R.attr.colorSecondaryContainer;
                fgAttr = com.google.android.material.R.attr.colorOnSecondaryContainer;
                break;
            case ERROR:
                bgAttr = com.google.android.material.R.attr.colorErrorContainer;
                fgAttr = com.google.android.material.R.attr.colorOnErrorContainer;
                break;
            case NEUTRAL:
            default:
                bgAttr = com.google.android.material.R.attr.colorSurfaceContainerHigh;
                fgAttr = MUTED;
                break;
        }
        view.setText(label);
        view.setTextColor(color(a, fgAttr));
        view.setBackground(shapeAttr(a, bgAttr, 999));
        if (iconRes != 0) {
            Drawable icon = tintedIcon(a, iconRes, fgAttr);
            if (icon != null) icon.setBounds(0, 0, dp(a, 14), dp(a, 14));
            view.setCompoundDrawablesRelative(icon, null, null, null);
            view.setCompoundDrawablePadding(dp(a, 6));
        } else {
            view.setCompoundDrawablesRelative(null, null, null, null);
            view.setCompoundDrawablePadding(0);
        }
    }

    static MaterialButtonToggleGroup toggleGroup(
            Activity a, int groupId, int[] ids, String[] labels) {
        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(a);
        group.setId(groupId);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        int[][] states = {new int[] {android.R.attr.state_checked}, new int[] {}};
        ColorStateList fill =
                new ColorStateList(
                        states,
                        new int[] {
                            color(a, com.google.android.material.R.attr.colorSecondaryContainer),
                            color(a, com.google.android.material.R.attr.colorSurface)
                        });
        ColorStateList textColors =
                new ColorStateList(
                        states,
                        new int[] {
                            color(
                                    a,
                                    com.google.android.material.R.attr.colorOnSecondaryContainer),
                            color(a, INK)
                        });
        for (int i = 0; i < ids.length; i++) {
            MaterialButton option =
                    new MaterialButton(
                            a, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            option.setId(ids[i]);
            option.setText(labels[i]);
            option.setCheckable(true);
            option.setAllCaps(false);
            TextViewCompat.setTextAppearance(option, Type.LABEL_LARGE.styleRes);
            option.setMinHeight(dp(a, 48));
            option.setMinimumHeight(dp(a, 48));
            option.setInsetTop(0);
            option.setInsetBottom(0);
            option.setBackgroundTintList(fill);
            option.setTextColor(textColors);
            option.setIconTint(textColors);
            option.setIconSize(dp(a, 16));
            option.setIconPadding(dp(a, 6));
            option.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
            option.setRippleColor(rippleColor(a));
            option.setStrokeColor(
                    ColorStateList.valueOf(
                            color(a, com.google.android.material.R.attr.colorOutline)));
            option.setStrokeWidth(Math.max(1, dp(a, 1)));
            group.addView(option, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        group.addOnButtonCheckedListener(
                (toggleGroup, checkedId, isChecked) -> {
                    MaterialButton btn = toggleGroup.findViewById(checkedId);
                    if (btn != null) btn.setIconResource(isChecked ? R.drawable.ic_check : 0);
                });
        return group;
    }

    static LinearProgressIndicator progressIndicator(Activity a) {
        LinearProgressIndicator bar = new LinearProgressIndicator(a);
        bar.setIndeterminate(true);
        bar.setIndicatorColor(color(a, ACCENT));
        bar.setTrackColor(
                color(a, com.google.android.material.R.attr.colorSurfaceContainerHighest));
        bar.setTrackThickness(dp(a, 6));
        bar.setTrackCornerRadius(dp(a, 3));
        bar.setIndicatorTrackGapSize(dp(a, 4));
        bar.setTrackStopIndicatorSize(dp(a, 4));
        return bar;
    }

    static MaterialAlertDialogBuilder dialog(Activity a) {
        return dialog(a, 0);
    }

    static MaterialAlertDialogBuilder dialog(Activity a, int iconRes) {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(a);
        if (iconRes != 0) {
            builder.setIcon(
                    tintedIcon(a, iconRes, com.google.android.material.R.attr.colorSecondary));
        }
        return builder;
    }

    static TextInputLayout textField(
            Activity a,
            int layoutId,
            int editTextId,
            String hint,
            String helper,
            int inputType) {
        TextInputLayout layout =
                new TextInputLayout(
                        a, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        if (layoutId != View.NO_ID) layout.setId(layoutId);
        int radius = dp(a, 12);
        layout.setBoxCornerRadii(radius, radius, radius, radius);
        layout.setHint(hint);
        if (helper != null && !helper.isEmpty()) layout.setHelperText(helper);
        layout.setErrorEnabled(true);
        layout.setEndIconMode(TextInputLayout.END_ICON_CLEAR_TEXT);

        M3EditText input = new M3EditText(layout.getContext());
        input.setId(editTextId);
        input.setSingleLine(true);
        input.setInputType(inputType);
        input.setTextColor(color(a, INK));
        layout.addView(input, new LinearLayout.LayoutParams(-1, -2));

        input.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        if (layout.getError() != null) layout.setError(null);
                    }
                });
        return layout;
    }

    static Spinner picker(Activity activity, String[] labels, String description) {
        Spinner picker = new Spinner(activity);
        picker.setContentDescription(description);
        setPickerItems(activity, picker, labels);
        field(activity, picker);
        return picker;
    }

    static <T> void setPickerItems(Activity activity, Spinner picker, T[] items) {
        ArrayAdapter<T> adapter = new ArrayAdapter<>(activity, R.layout.m3_dropdown_item, items);
        adapter.setDropDownViewResource(R.layout.m3_dropdown_item);
        picker.setAdapter(adapter);
        picker.setPopupBackgroundResource(R.drawable.m3_popup_background);
    }

    static <T> void setPickerItems(Activity activity, Spinner picker, List<T> items) {
        ArrayAdapter<T> adapter = new ArrayAdapter<>(activity, R.layout.m3_dropdown_item, items);
        adapter.setDropDownViewResource(R.layout.m3_dropdown_item);
        picker.setAdapter(adapter);
        picker.setPopupBackgroundResource(R.drawable.m3_popup_background);
    }

    static Button button(Activity a, int labelRes, ButtonStyle style) {
        return button(a, a.getString(labelRes), style, 0);
    }

    static Button button(Activity a, int labelRes, ButtonStyle style, int iconRes) {
        return button(a, a.getString(labelRes), style, iconRes);
    }

    static Button button(Activity a, String label, ButtonStyle style, int iconRes) {
        MaterialButton button = new MaterialButton(a);
        button.setText(label);
        styleButton(a, button, style, iconRes);
        return button;
    }

    static void styleButton(
            Activity a, MaterialButton button, ButtonStyle style, int iconRes) {
        button.setAllCaps(false);
        TextViewCompat.setTextAppearance(button, Type.LABEL_LARGE.styleRes);
        button.setMinHeight(dp(a, 48));
        button.setMinimumHeight(dp(a, 48));
        button.setMinWidth(0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setCornerRadius(dp(a, 24));
        button.setElevation(0f);
        button.setStateListAnimator(null);
        button.setPadding(dp(a, 20), dp(a, 10), dp(a, 20), dp(a, 10));

        int onSurface = color(a, INK);
        int disabledBg = ColorUtils.setAlphaComponent(onSurface, 31);
        int disabledFg = ColorUtils.setAlphaComponent(onSurface, 97);
        int[][] states = {new int[] {-android.R.attr.state_enabled}, new int[] {}};

        int enabledBg;
        int enabledFg;
        ColorStateList stroke = null;
        int strokeWidth = 0;
        switch (style) {
            case FILLED:
                enabledBg = color(a, ACCENT);
                enabledFg = color(a, com.google.android.material.R.attr.colorOnPrimary);
                break;
            case TONAL:
                enabledBg = color(a, com.google.android.material.R.attr.colorSecondaryContainer);
                enabledFg = color(a, com.google.android.material.R.attr.colorOnSecondaryContainer);
                break;
            case OUTLINED:
                enabledBg = Color.TRANSPARENT;
                disabledBg = Color.TRANSPARENT;
                enabledFg = color(a, ACCENT);
                strokeWidth = Math.max(1, dp(a, 1));
                stroke =
                        new ColorStateList(
                                states,
                                new int[] {
                                    ColorUtils.setAlphaComponent(onSurface, 31),
                                    color(a, com.google.android.material.R.attr.colorOutline)
                                });
                break;
            case ERROR_TEXT:
                enabledBg = Color.TRANSPARENT;
                disabledBg = Color.TRANSPARENT;
                enabledFg = color(a, ERROR);
                break;
            case TEXT:
            default:
                enabledBg = Color.TRANSPARENT;
                disabledBg = Color.TRANSPARENT;
                enabledFg = color(a, ACCENT);
                break;
        }

        ColorStateList fgColors =
                new ColorStateList(states, new int[] {disabledFg, enabledFg});
        button.setTextColor(fgColors);
        button.setBackgroundTintList(
                new ColorStateList(states, new int[] {disabledBg, enabledBg}));
        button.setStrokeWidth(strokeWidth);
        if (stroke != null) button.setStrokeColor(stroke);

        int rippleBase = style == ButtonStyle.ERROR_TEXT ? color(a, ERROR) : color(a, ACCENT);
        button.setRippleColor(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(rippleBase, 38)));

        if (iconRes != 0) {
            button.setIconResource(iconRes);
            button.setIconSize(dp(a, 18));
            button.setIconPadding(dp(a, 8));
            button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
            button.setIconTint(fgColors);
        } else {
            button.setIcon(null);
        }
    }

    static GradientDrawable shapeAttr(Context context, int colorAttr, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color(context, colorAttr));
        shape.setCornerRadius(dp(context, radiusDp));
        return shape;
    }

    static GradientDrawable outlinedShape(
            Context context, int fillAttr, int strokeAttr, int strokeDp, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color(context, fillAttr));
        shape.setStroke(Math.max(1, dp(context, strokeDp)), color(context, strokeAttr));
        shape.setCornerRadius(dp(context, radiusDp));
        return shape;
    }

    static void choice(Activity a, MaterialRadioButton button) {
        button.setTextColor(color(a, INK));
        TextViewCompat.setTextAppearance(button, Type.BODY_LARGE.styleRes);
        button.setTextColor(color(a, INK));
        button.setMinHeight(dp(a, 48));
        button.setPadding(dp(a, 12), dp(a, 6), dp(a, 16), dp(a, 6));
        button.setButtonTintList(
                new ColorStateList(
                        new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
                        new int[] {color(a, ACCENT), color(a, MUTED)}));

        StateListDrawable states = new StateListDrawable();
        GradientDrawable checked =
                outlinedShape(
                        a,
                        com.google.android.material.R.attr.colorPrimaryContainer,
                        ACCENT,
                        2,
                        16);
        GradientDrawable unchecked =
                outlinedShape(
                        a,
                        com.google.android.material.R.attr.colorSurfaceContainerHigh,
                        com.google.android.material.R.attr.colorOutlineVariant,
                        1,
                        16);
        states.addState(new int[] {android.R.attr.state_checked}, checked);
        states.addState(new int[] {}, unchecked);
        button.setBackground(
                new RippleDrawable(rippleColor(a), states, shapeAttr(a, INK, 16)));
        RadioGroup.LayoutParams params = new RadioGroup.LayoutParams(-1, -2);
        params.bottomMargin = dp(a, 6);
        button.setLayoutParams(params);
    }

    static void field(Activity a, View field) {
        field.setMinimumHeight(dp(a, 56));
        field.setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 8));
        Drawable background =
                outlinedShape(
                        a,
                        com.google.android.material.R.attr.colorSurface,
                        com.google.android.material.R.attr.colorOutline,
                        1,
                        12);
        if (field instanceof Spinner) {
            Drawable chevron = tintedIcon(a, R.drawable.ic_chevron_down, MUTED);
            if (chevron != null) {
                LayerDrawable layers = new LayerDrawable(new Drawable[] {background, chevron});
                layers.setLayerSize(1, dp(a, 24), dp(a, 24));
                layers.setLayerGravity(1, Gravity.END | Gravity.CENTER_VERTICAL);
                layers.setLayerInset(1, 0, 0, dp(a, 12), 0);
                background = layers;
            }
            field.setPadding(0, dp(a, 2), dp(a, 40), dp(a, 2));
        }
        field.setBackground(
                new RippleDrawable(rippleColor(a), background, shapeAttr(a, INK, 12)));
    }

    static void heading(Activity a, LinearLayout parent, String title, String subtitle) {
        parent.addView(text(a, title, Type.TITLE_LARGE, INK));
        gap(a, parent, 4);
        parent.addView(text(a, subtitle, Type.BODY_MEDIUM, MUTED));
        gap(a, parent, 14);
    }

    static TextView text(Activity a, CharSequence value, Type type, int colorAttr) {
        TextView text = new TextView(a);
        text.setText(value);
        TextViewCompat.setTextAppearance(text, type.styleRes);
        text.setTextColor(color(a, colorAttr));
        return text;
    }

    static void gap(Activity a, LinearLayout layout, int height) {
        View gap = new View(a);
        layout.addView(gap, new LinearLayout.LayoutParams(1, dp(a, height)));
    }

    static void snackbar(Activity a, CharSequence message) {
        View anchor = a.findViewById(android.R.id.content);
        if (anchor != null) Snackbar.make(anchor, message, Snackbar.LENGTH_LONG).show();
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
