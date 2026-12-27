package dev.jwigankow.patches.extension.sync;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.view.WindowManager;

@SuppressWarnings("unused")
public final class WindowMetricsPatch {

    private WindowMetricsPatch() {
    }

    public static int getWindowWidth() {
        Rect bounds = getBounds();
        if (bounds == null) {
            return -1;
        }
        int width = bounds.width();
        return width > 0 ? width : -1;
    }

    public static int getWindowHeight() {
        Rect bounds = getBounds();
        if (bounds == null) {
            return -1;
        }
        int height = bounds.height();
        return height > 0 ? height : -1;
    }

    private static Rect getBounds() {
        if (Build.VERSION.SDK_INT < 30) {
            return null;
        }
        try {
            Activity activity = FoldableState.getCurrentActivity();
            if (activity != null) {
                WindowManager wm = activity.getWindowManager();
                if (wm != null) {
                    return wm.getCurrentWindowMetrics().getBounds();
                }
            }
            Context appContext = FoldableState.getAppContext();
            if (appContext != null) {
                WindowManager wm = (WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) {
                    return wm.getCurrentWindowMetrics().getBounds();
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
        return null;
    }
}
