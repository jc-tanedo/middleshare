package dev.middleshare;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Spinner;

import java.util.ArrayList;
import java.util.List;

/** Overrides belong to the saved Android component, even when favorites are reordered. */
final class FavoriteProfile {
    enum Images {
        DEFAULT("Use media defaults"),
        COMPACT_PRIVATE("Compact · strip photo metadata"),
        FULL("High quality · keep original dimensions");
        final String label;

        Images(String label) {
            this.label = label;
        }
    }

    private static String key(ComponentName target) {
        return "favorite_profile_" + target.flattenToString();
    }

    static void clear(SharedPreferences.Editor editor, ComponentName target) {
        editor.remove(key(target)).remove(key(target) + ":video");
    }

    static void save(Context context, ComponentName target, Images image, VideoQuality video) {
        if (!Settings.getFavorites(context).contains(target)) return;
        SharedPreferences.Editor editor = Settings.prefs(context).edit();
        editor.putString(key(target), image.name());
        editor.putString(key(target) + ":video", video == null ? null : video.name());
        editor.apply();
    }

    private static Images images(Context context, ComponentName target) {
        if (target == null) return Images.DEFAULT;
        try {
            return Images.valueOf(
                    Settings.prefs(context).getString(key(target), Images.DEFAULT.name()));
        } catch (IllegalArgumentException invalid) {
            return Images.DEFAULT;
        }
    }

    static ImageProcessor.Options options(Context context, ComponentName target) {
        ImageProcessor.Options defaults = ImageProcessor.Options.fromSettings(context);
        Images image = images(context, target);
        if (image == Images.DEFAULT) return defaults;
        boolean compact = image == Images.COMPACT_PRIVATE;
        return new ImageProcessor.Options(
                defaults.format,
                compact ? Settings.ImageQuality.COMPACT : Settings.ImageQuality.HIGH,
                compact || defaults.stripMetadata,
                defaults.preserveAnimatedWebp);
    }

    static VideoQuality video(Context context, ComponentName target) {
        String value = Settings.prefs(context).getString(key(target) + ":video", null);
        return value == null ? null : VideoQuality.parse(value);
    }

    static String summary(Context context, ComponentName target) {
        VideoQuality preset = video(context, target);
        return images(context, target).label
                + " · "
                + (preset == null
                        ? context.getString(R.string.favorite_profile_use_video_default)
                        : preset.label);
    }

    static void edit(Activity activity, ComponentName target, Runnable changed) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = Ui.dp(activity, 24);
        form.setPadding(padding, Ui.dp(activity, 12), padding, 0);
        List<String> imageChoices = new ArrayList<>();
        for (Images image : Images.values()) imageChoices.add(image.label);
        Spinner image =
                choice(
                        activity,
                        form,
                        activity.getString(R.string.favorite_profile_images),
                        imageChoices,
                        images(activity, target).ordinal());
        Ui.gap(activity, form, 14);
        List<String> videoChoices = new ArrayList<>();
        videoChoices.add(activity.getString(R.string.favorite_profile_use_video_default));
        for (VideoQuality quality : VideoQuality.values()) videoChoices.add(quality.label);
        VideoQuality saved = video(activity, target);
        Spinner video =
                choice(
                        activity,
                        form,
                        activity.getString(R.string.favorite_profile_video),
                        videoChoices,
                        saved == null ? 0 : saved.ordinal() + 1);
        Ui.gap(activity, form, 16);
        Ui.callout(
                activity,
                form,
                View.NO_ID,
                R.drawable.ic_info,
                null,
                activity.getString(R.string.favorite_profile_note),
                Ui.Tone.INFO);
        Ui.dialog(activity, R.drawable.ic_tune)
                .setTitle(ShareDestinations.label(activity, target))
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.favorite_profile_save,
                        (dialog, which) -> {
                            int position = video.getSelectedItemPosition();
                            save(
                                    activity,
                                    target,
                                    Images.values()[image.getSelectedItemPosition()],
                                    position == 0 ? null : VideoQuality.values()[position - 1]);
                            changed.run();
                        })
                .show();
    }

    private static Spinner choice(
            Activity activity,
            LinearLayout form,
            String label,
            List<String> choices,
            int selected) {
        form.addView(Ui.text(activity, label, Ui.Type.TITLE_SMALL, Ui.INK));
        Ui.gap(activity, form, 6);
        Spinner spinner = Ui.picker(activity, choices.toArray(new String[0]), label);
        spinner.setSelection(selected);
        form.addView(spinner, new LinearLayout.LayoutParams(-1, -2));
        return spinner;
    }
}
