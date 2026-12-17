package dev.middleshare;

import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.View;
import android.view.View.MeasureSpec;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

final class UiPreviewCapture {
    private static final int VIEWPORT_WIDTH_DP = 412;
    private static final int VIEWPORT_HEIGHT_DP = 915;
    private static final int SCRIM_COLOR = 0x52000000;

    static void captureFullScreen(Activity activity, String filename) throws IOException {
        shadowOf(Looper.getMainLooper()).idle();
        int widthPx = Ui.dp(activity, VIEWPORT_WIDTH_DP);
        int minHeightPx = Ui.dp(activity, VIEWPORT_HEIGHT_DP);

        ViewGroup contentRoot = activity.findViewById(android.R.id.content);
        View target = contentRoot.getChildAt(0);
        if (target instanceof LinearLayout && ((LinearLayout) target).getChildCount() >= 2) {
            LinearLayout wrapper = (LinearLayout) target;
            View headerBar = wrapper.getChildAt(0);
            ScrollView innerScroll = findScrollView(wrapper.getChildAt(1));
            if (innerScroll != null && innerScroll.getChildCount() > 0) {
                View body = innerScroll.getChildAt(0);
                headerBar.measure(
                        MeasureSpec.makeMeasureSpec(widthPx, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                body.measure(
                        MeasureSpec.makeMeasureSpec(widthPx, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int headerH = headerBar.getMeasuredHeight();
                int bodyH = body.getMeasuredHeight();
                int totalH = Math.max(minHeightPx, headerH + bodyH);
                headerBar.layout(0, 0, widthPx, headerH);
                body.layout(0, 0, widthPx, Math.max(totalH - headerH, bodyH));
                jumpAnimations(wrapper);

                Bitmap bitmap = Bitmap.createBitmap(widthPx, totalH, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                canvas.drawColor(Ui.color(activity, android.R.attr.colorBackground));
                headerBar.draw(canvas);
                canvas.save();
                canvas.translate(0, headerH);
                body.draw(canvas);
                canvas.restore();
                verifyAndSave(bitmap, filename);
                return;
            }
        }
        ScrollView scroll = findScrollView(target);
        View renderTarget = scroll != null && scroll.getChildCount() > 0 ? scroll.getChildAt(0) : target;

        renderTarget.measure(
                MeasureSpec.makeMeasureSpec(widthPx, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int heightPx = Math.max(minHeightPx, renderTarget.getMeasuredHeight());
        renderTarget.layout(0, 0, widthPx, heightPx);
        jumpAnimations(renderTarget);

        Bitmap bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Ui.color(activity, android.R.attr.colorBackground));
        renderTarget.draw(canvas);
        verifyAndSave(bitmap, filename);
    }

    static void captureViewport(Activity activity, String filename) throws IOException {
        shadowOf(Looper.getMainLooper()).idle();
        int widthPx = Ui.dp(activity, VIEWPORT_WIDTH_DP);
        int heightPx = Ui.dp(activity, VIEWPORT_HEIGHT_DP);
        Bitmap bitmap = renderHostViewport(activity, widthPx, heightPx);
        verifyAndSave(bitmap, filename);
    }

    static void captureSheet(Activity activity, String filename) throws IOException {
        shadowOf(Looper.getMainLooper()).idle();
        int widthPx = Ui.dp(activity, VIEWPORT_WIDTH_DP);
        int viewportHeightPx = Ui.dp(activity, VIEWPORT_HEIGHT_DP);
        int maxSheetHeightPx = Ui.dp(activity, 840);

        View content = activity.findViewById(android.R.id.content);
        content.measure(
                MeasureSpec.makeMeasureSpec(widthPx, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(maxSheetHeightPx, MeasureSpec.AT_MOST));
        int sheetHeight = Math.max(Ui.dp(activity, 200), content.getMeasuredHeight());
        content.layout(0, 0, widthPx, sheetHeight);
        jumpAnimations(content);

        Bitmap bitmap = Bitmap.createBitmap(widthPx, viewportHeightPx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Ui.isNight(activity) ? 0xFF1E222A : 0xFFECEEE9);
        canvas.drawColor(SCRIM_COLOR);

        int top = viewportHeightPx - sheetHeight;
        Drawable sheetBg = ContextCompat.getDrawable(activity, R.drawable.share_sheet_background);
        if (sheetBg != null) {
            sheetBg.setBounds(0, top, widthPx, viewportHeightPx);
            sheetBg.draw(canvas);
        }
        canvas.save();
        canvas.translate(0, top);
        content.draw(canvas);
        canvas.restore();
        verifyAndSave(bitmap, filename);
    }

    static void captureDialog(
            Activity host, AlertDialog dialog, int widthDp, String filename) throws IOException {
        shadowOf(Looper.getMainLooper()).idle();
        int widthPx = Ui.dp(host, VIEWPORT_WIDTH_DP);
        int heightPx = Ui.dp(host, VIEWPORT_HEIGHT_DP);
        Bitmap bitmap = renderHostViewport(host, widthPx, heightPx);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(SCRIM_COLOR);

        View dialogDecor = dialog.getWindow().getDecorView();
        int dialogWidth = Ui.dp(host, widthDp);
        int maxDialogHeight = Ui.dp(host, 780);
        dialogDecor.measure(
                MeasureSpec.makeMeasureSpec(dialogWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(maxDialogHeight, MeasureSpec.AT_MOST));
        int dw = dialogDecor.getMeasuredWidth();
        int dh = dialogDecor.getMeasuredHeight();
        dialogDecor.layout(0, 0, dw, dh);
        jumpAnimations(dialogDecor);

        int left = Math.max(0, (widthPx - dw) / 2);
        int top = Math.max(0, (heightPx - dh) / 2);
        canvas.save();
        canvas.translate(left, top);
        dialogDecor.draw(canvas);
        canvas.restore();
        verifyAndSave(bitmap, filename);
    }

    private static Bitmap renderHostViewport(Activity activity, int widthPx, int heightPx) {
        View decor = activity.getWindow().getDecorView();
        decor.measure(
                MeasureSpec.makeMeasureSpec(widthPx, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(heightPx, MeasureSpec.EXACTLY));
        decor.layout(0, 0, widthPx, heightPx);
        jumpAnimations(decor);

        Bitmap bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Ui.color(activity, android.R.attr.colorBackground));
        decor.draw(canvas);
        return bitmap;
    }

    private static ScrollView findScrollView(View view) {
        if (view instanceof ScrollView) return (ScrollView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ScrollView found = findScrollView(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void jumpAnimations(View view) {
        view.jumpDrawablesToCurrentState();
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                jumpAnimations(group.getChildAt(i));
            }
        }
    }

    private static void verifyAndSave(Bitmap bitmap, String filename) throws IOException {
        try {
            int first = bitmap.getPixel(0, 0);
            boolean varied = false;
            int stepX = Math.max(1, bitmap.getWidth() / 32);
            int stepY = Math.max(1, bitmap.getHeight() / 48);
            for (int y = 0; y < bitmap.getHeight() && !varied; y += stepY) {
                for (int x = 0; x < bitmap.getWidth(); x += stepX) {
                    if (bitmap.getPixel(x, y) != first) {
                        varied = true;
                        break;
                    }
                }
            }
            assertTrue("Rendered bitmap for " + filename + " should not be uniform", varied);

            String dir = System.getenv("MIDDLESHARE_SCREENSHOTS_DIR");
            if (dir != null && !dir.isBlank()) {
                File outDir = new File(dir);
                outDir.mkdirs();
                try (FileOutputStream out = new FileOutputStream(new File(outDir, filename))) {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
                }
            }
        } finally {
            bitmap.recycle();
        }
    }
}
