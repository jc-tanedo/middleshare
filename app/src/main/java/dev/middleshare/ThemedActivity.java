package dev.middleshare;

import android.content.Context;

import androidx.appcompat.app.AppCompatActivity;

/** Applies the saved theme before any Activity resources or views are created. */
abstract class ThemedActivity extends AppCompatActivity {
    @Override
    protected void attachBaseContext(Context base) {
        getDelegate().setLocalNightMode(Ui.nightMode(base));
        super.attachBaseContext(Ui.themedContext(base));
    }
}
