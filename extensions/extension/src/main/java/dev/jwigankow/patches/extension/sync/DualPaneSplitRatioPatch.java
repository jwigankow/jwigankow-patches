package dev.jwigankow.patches.extension.sync;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

@SuppressWarnings("unused")
public final class DualPaneSplitRatioPatch {

    public static final String PREF_KEY = "foldable_dual_pane_ratio";
    private static final String DEFAULT_RATIO = "50";
    private static final String RATIO_CREASE = "crease";

    private static volatile String splitRatio = DEFAULT_RATIO;

    static {
        FoldableState.registerFoldableSettingKey(PREF_KEY);
        FoldableState.registerSettingsReloadListener(new Runnable() {
            @Override
            public void run() {
                reload();
            }
        });
    }

    private DualPaneSplitRatioPatch() {
    }

    public static void ensureRegistered() {
        // Triggers static initializer.
    }

    public static void applySplitRatio(final LinearLayout container) {
        if (container == null || !FoldableState.isFoldableDevice()) {
            return;
        }
        reload();
        container.post(new Runnable() {
            @Override
            public void run() {
                updatePanes(container);
            }
        });
        container.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if ((right - left) != (oldRight - oldLeft)) {
                    updatePanes(container);
                }
            }
        });
    }

    private static void updatePanes(LinearLayout container) {
        if (container.getChildCount() < 2) {
            return;
        }
        if (hasSyncUpCustomPaneShare(container)) {
            return;
        }
        View leftPane = container.getChildAt(0);
        View rightPane = findSecondPane(container);
        if (rightPane == null || rightPane == leftPane || rightPane.getVisibility() != View.VISIBLE) {
            return;
        }
        ViewGroup.LayoutParams rawLeft = leftPane.getLayoutParams();
        ViewGroup.LayoutParams rawRight = rightPane.getLayoutParams();
        if (!(rawLeft instanceof LinearLayout.LayoutParams)
                || !(rawRight instanceof LinearLayout.LayoutParams)) {
            return;
        }
        LinearLayout.LayoutParams leftLp = (LinearLayout.LayoutParams) rawLeft;
        LinearLayout.LayoutParams rightLp = (LinearLayout.LayoutParams) rawRight;

        String ratio = splitRatio;
        boolean changed = false;
        if (RATIO_CREASE.equals(ratio)) {
            int totalWidth = container.getWidth();
            if (totalWidth <= 0) {
                return;
            }
            int half = totalWidth / 2;
            int remainder = totalWidth - half;
            if (leftLp.width != half || leftLp.weight != 0f
                    || rightLp.width != remainder || rightLp.weight != 0f) {
                leftLp.width = half;
                leftLp.weight = 0f;
                rightLp.width = remainder;
                rightLp.weight = 0f;
                changed = true;
            }
        } else {
            int leftWeight = FoldableState.parseIntClamped(ratio, 50, 35, 65);
            int rightWeight = 100 - leftWeight;
            if (leftLp.width != 0 || leftLp.weight != leftWeight
                    || rightLp.width != 0 || rightLp.weight != rightWeight) {
                leftLp.width = 0;
                leftLp.weight = leftWeight;
                rightLp.width = 0;
                rightLp.weight = rightWeight;
                changed = true;
            }
        }

        if (changed) {
            leftPane.setLayoutParams(leftLp);
            rightPane.setLayoutParams(rightLp);
        }
    }

    private static View findSecondPane(LinearLayout container) {
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if ("TabletSecondPaneFrameLayout".equals(child.getClass().getSimpleName())) {
                return child;
            }
        }
        return container.getChildAt(1);
    }

    private static boolean hasSyncUpCustomPaneShare(LinearLayout container) {
        if (!FoldableState.getBooleanPref("sync_up_panes_resize", false)) {
            return false;
        }
        boolean landscape = container.getWidth() > container.getHeight();
        String key = landscape ? "sync_up_panes_share_landscape" : "sync_up_panes_share_portrait";
        String saved = FoldableState.getStringPref(key, "");
        return saved != null && !saved.isEmpty();
    }

    private static void reload() {
        String raw = FoldableState.getStringPref(PREF_KEY, DEFAULT_RATIO);
        splitRatio = raw != null && !raw.isEmpty() ? raw : DEFAULT_RATIO;
    }
}
