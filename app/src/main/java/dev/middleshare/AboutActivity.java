package dev.middleshare;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.divider.MaterialDivider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.List;

public final class AboutActivity extends ThemedActivity {
    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));

        // The list recycles component rows, including the large native runtime inventory.
        ListView list = new ListView(this);
        list.setId(R.id.credits_list);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 24));
        Ui.toolbarScreen(this, getString(R.string.about_title), list, this::finish);

        LinearLayout heroCard = Ui.card(this, header);
        heroCard.addView(
                Ui.text(
                        this,
                        getString(R.string.about_title),
                        Ui.Type.HEADLINE_SMALL,
                        Ui.INK));
        String version;
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            version = "";
        }
        Ui.gap(this, heroCard, 8);
        LinearLayout badgeRow = new LinearLayout(this);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        badgeRow.addView(
                Ui.pill(
                        this,
                        getString(R.string.app_version, version),
                        Ui.Tone.ACCENT,
                        R.drawable.ic_check));
        heroCard.addView(badgeRow);
        Ui.gap(this, heroCard, 12);
        heroCard.addView(
                Ui.text(this, getString(R.string.about_intro), Ui.Type.BODY_MEDIUM, Ui.MUTED));
        Ui.gap(this, heroCard, 16);
        Button projectLicense =
                Ui.button(this, R.string.app_license, Ui.ButtonStyle.TONAL, R.drawable.ic_info);
        projectLicense.setOnClickListener(
                v ->
                        showLicenses(
                                getString(R.string.app_name),
                                new JSONArray().put("licenses/MiddleShare.txt")));
        heroCard.addView(projectLicense, new LinearLayout.LayoutParams(-1, -2));
        Ui.gap(this, heroCard, 8);
        Button projectSource =
                Ui.button(
                        this, R.string.project_source, Ui.ButtonStyle.OUTLINED, R.drawable.ic_link);
        projectSource.setOnClickListener(
                v -> openSource("https://github.com/jc-tanedo/middleshare"));
        heroCard.addView(projectSource, new LinearLayout.LayoutParams(-1, -2));

        list.addHeaderView(header, null, false);
        try {
            List<JSONObject> entries = CreditsCatalog.load(this);
            list.setAdapter(new CreditAdapter(entries));
            list.setOnItemClickListener(
                    (parent, view, position, id) -> {
                        int index = position - list.getHeaderViewsCount();
                        if (index >= 0 && index < entries.size()) showComponent(entries.get(index));
                    });
        } catch (IOException e) {
            Ui.callout(
                    this,
                    header,
                    View.NO_ID,
                    R.drawable.ic_error,
                    null,
                    getString(R.string.credits_unavailable),
                    Ui.Tone.ERROR);
            list.setAdapter(new CreditAdapter(java.util.Collections.emptyList()));
        }
    }

    private void showComponent(JSONObject entry) {
        String details =
                entry.optString("version")
                        + "\n\n"
                        + entry.optString("license")
                        + "\n\n"
                        + entry.optString("id");
        if (entry.optString("category").equals("Build and test tools"))
            details += "\n\n" + getString(R.string.development_only);
        Ui.dialog(this, R.drawable.ic_info)
                .setTitle(entry.optString("name"))
                .setMessage(details)
                .setPositiveButton(
                        R.string.license_texts,
                        (dialog, which) ->
                                showLicenses(
                                        entry.optString("name"),
                                        entry.optJSONArray("noticeAssets")))
                .setNeutralButton(
                        R.string.source, (dialog, which) -> openSource(entry.optString("source")))
                .setNegativeButton(R.string.close, null)
                .show();
    }

    private void showLicenses(String title, JSONArray assets) {
        StringBuilder contents = new StringBuilder();
        try {
            if (assets == null || assets.length() == 0) throw new IOException("No license text");
            for (int i = 0; i < assets.length(); i++) {
                if (i > 0) contents.append("\n\n────────────────\n\n");
                contents.append(CreditsCatalog.read(this, assets.optString(i)));
            }
        } catch (IOException e) {
            contents.append(getString(R.string.credits_unavailable));
        }
        TextView text = Ui.text(this, contents.toString(), Ui.Type.BODY_SMALL, Ui.INK);
        text.setTextIsSelectable(true);
        text.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 14));
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(
                Ui.color(this, com.google.android.material.R.attr.colorSurfaceContainerLow));
        scroll.addView(text);
        Ui.dialog(this, R.drawable.ic_info)
                .setTitle(title)
                .setView(scroll)
                .setPositiveButton(R.string.close, null)
                .show();
    }

    private void openSource(String source) {
        Uri uri = Uri.parse(source);
        if (!"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme())) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException e) {
            Ui.snackbar(this, getString(R.string.no_browser));
        }
    }

    private static final class CreditHolder {
        final TextView category;
        final TextView name;
        final TextView detail;

        CreditHolder(TextView category, TextView name, TextView detail) {
            this.category = category;
            this.name = name;
            this.detail = detail;
        }
    }

    private final class CreditAdapter extends BaseAdapter {
        private final List<JSONObject> entries;

        CreditAdapter(List<JSONObject> entries) {
            this.entries = entries;
        }

        @Override
        public int getCount() {
            return entries.size();
        }

        @Override
        public JSONObject getItem(int position) {
            return entries.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            LinearLayout container;
            CreditHolder holder;
            if (recycled instanceof LinearLayout && recycled.getTag() instanceof CreditHolder) {
                container = (LinearLayout) recycled;
                holder = (CreditHolder) container.getTag();
            } else {
                container = new LinearLayout(AboutActivity.this);
                container.setOrientation(LinearLayout.VERTICAL);

                LinearLayout row = new LinearLayout(AboutActivity.this);
                row.setDuplicateParentStateEnabled(true);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(
                        Ui.dp(AboutActivity.this, 10),
                        Ui.dp(AboutActivity.this, 14),
                        Ui.dp(AboutActivity.this, 10),
                        Ui.dp(AboutActivity.this, 14));
                row.setBackground(
                        new RippleDrawable(
                                Ui.rippleColor(AboutActivity.this),
                                null,
                                Ui.shapeAttr(AboutActivity.this, Ui.INK, 12)));

                LinearLayout labels = new LinearLayout(AboutActivity.this);
                labels.setOrientation(LinearLayout.VERTICAL);
                TextView category = Ui.text(AboutActivity.this, "", Ui.Type.LABEL_SMALL, Ui.ACCENT);
                TextView name = Ui.text(AboutActivity.this, "", Ui.Type.TITLE_MEDIUM, Ui.INK);
                TextView detail = Ui.text(AboutActivity.this, "", Ui.Type.BODY_SMALL, Ui.MUTED);
                labels.addView(category);
                labels.addView(name);
                labels.addView(detail);
                LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1f);
                labelParams.setMarginEnd(Ui.dp(AboutActivity.this, 12));
                row.addView(labels, labelParams);

                ImageView chevron = new ImageView(AboutActivity.this);
                chevron.setImageDrawable(
                        Ui.tintedIcon(AboutActivity.this, R.drawable.ic_chevron_right, Ui.MUTED));
                chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(
                        chevron,
                        new LinearLayout.LayoutParams(
                                Ui.dp(AboutActivity.this, 20), Ui.dp(AboutActivity.this, 20)));

                container.addView(row, new LinearLayout.LayoutParams(-1, -2));

                MaterialDivider divider = new MaterialDivider(AboutActivity.this);
                divider.setDividerColor(
                        Ui.color(
                                AboutActivity.this,
                                com.google.android.material.R.attr.colorOutlineVariant));
                container.addView(
                        divider,
                        new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(AboutActivity.this, 1))));

                holder = new CreditHolder(category, name, detail);
                container.setTag(holder);
            }
            JSONObject entry = entries.get(position);
            holder.category.setText(entry.optString("category"));
            holder.name.setText(entry.optString("name"));
            String subtitle = entry.optString("version") + " · " + entry.optString("license");
            if (entry.optString("category").equals("Build and test tools"))
                subtitle = getString(R.string.development_only) + "\n" + subtitle;
            holder.detail.setText(subtitle);
            return container;
        }
    }
}
