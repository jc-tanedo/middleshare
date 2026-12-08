# Adopt Material 3 Components in the Main App

MiddleShare previously built every settings screen and Share Entry sheet strictly with framework Android widgets (`Activity`, `GradientDrawable`, `RadioGroup`, and `Spinner`) so the `core` APK had zero external UI dependencies. Upgrading to grouped settings, progressive disclosure, tonal badges, and determinate linear progress indicators pushed hand-drawn framework views toward brittle boilerplate and inconsistent light/dark styling.

We decided to adopt `com.google.android.material:material` (`1.12.0`) and `AppCompatActivity` (`ThemedActivity`) across both the `core` main app and the optional Video Add-on, mapping Sage Light and Nord Dark tonal color roles onto `Theme.Material3.DayNight.NoActionBar` with R8 code and resource shrinking (`minifyEnabled true`, `shrinkResources true`).

## Considered Options

- **Continue hand-drawing framework widgets**: avoids Material/AndroidX runtime dependencies in `core`, but duplicates elevation, ripple, toggle-group, and progress states that Material 3 provides natively and inconsistently handles dialog surfaces in dark mode.

## Consequences

- The `core` APK now includes Apache-2.0 Material Components and AndroidX UI libraries (listed under *Main app & video add-on · Android libraries* in **About & open-source licenses** and enforced by `verifyThirdPartyCredits`), while remaining strictly free of video native libraries and `yt-dlp` (`0` `.so` files, `0` `ytdlp` assets, `~2.35 MiB` shrunk universal release APK).
- All activities extend `AppCompatActivity`, requiring `onRetainCustomNonConfigurationInstance` / `getLastCustomNonConfigurationInstance` instead of framework non-configuration instance methods, and Robolectric dialog tests inspect `androidx.appcompat.app.AlertDialog` via `ShadowDialog`.
