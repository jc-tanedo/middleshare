package dev.middleshare;

import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.color.DynamicColors;

/** Applies the saved theme, optional Dynamic Color, and edge-to-edge system bars. */
abstract class ThemedActivity extends AppCompatActivity {
    @Override
    protected void attachBaseContext(Context base) {
        getDelegate().setLocalNightMode(Ui.nightMode(base));
        super.attachBaseContext(Ui.themedContext(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (Settings.isDynamicColor(this) && Settings.isDynamicColorAvailable()) {
            DynamicColors.applyToActivityIfAvailable(this);
        }
        super.onCreate(savedInstanceState);
        if (usesEdgeToEdge()) {
            SystemBarStyle barStyle =
                    Ui.isNight(this)
                            ? SystemBarStyle.dark(Color.TRANSPARENT)
                            : SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT);
            EdgeToEdge.enable(this, barStyle, barStyle);
        }
    }

    protected boolean usesEdgeToEdge() {
        return true;
    }
}
