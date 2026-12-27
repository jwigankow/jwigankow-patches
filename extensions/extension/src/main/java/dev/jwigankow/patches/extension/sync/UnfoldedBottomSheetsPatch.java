package dev.jwigankow.patches.extension.sync;

import android.view.ViewGroup;
import android.widget.FrameLayout;

@SuppressWarnings("unused")
public final class UnfoldedBottomSheetsPatch {

    public static final String WIDTH_PREF_KEY = "foldable_bottom_sheet_width";
    public static final String ANCHOR_PREF_KEY = "foldable_bottom_sheet_anchor";
    private static final int DEFAULT_WIDTH_PERCENT = 80;

    private static volatile int widthPercent = DEFAULT_WIDTH_PERCENT;
    private static volatile boolean anchorUnfolded;

    static {
        FoldableState.registerFoldableSettingKey(WIDTH_PREF_KEY);
        FoldableState.registerFoldableSettingKey(ANCHOR_PREF_KEY);
        FoldableState.registerSettingsReloadListener(new Runnable() {
            @Override
            public void run() {
                reload();
            }
        });
    }

    private UnfoldedBottomSheetsPatch() {
    }

    public static void ensureRegistered() {
        // Triggers static initializer.
    }

    public static boolean applyBottomSheetWidth(FrameLayout sheet, int screenWidthPx) {
        if (sheet == null
                || screenWidthPx <= 0
                || !FoldableState.isFoldableDevice()
                || !FoldableState.isUnfolded()) {
            return false;
        }
        ViewGroup.LayoutParams lp = sheet.getLayoutParams();
        if (lp == null) {
            return false;
        }
        int pct = widthPercent;
        if (pct >= 100) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        } else {
            lp.width = (int) (screenWidthPx * (pct / 100.0f));
        }
        sheet.requestLayout();
        return true;
    }

    public static boolean overrideAnchorCheck(boolean original) {
        return original || (anchorUnfolded
                && FoldableState.isFoldableDevice()
                && FoldableState.isUnfolded());
    }

    private static void reload() {
        String rawWidth = FoldableState.getStringPref(WIDTH_PREF_KEY, String.valueOf(DEFAULT_WIDTH_PERCENT));
        widthPercent = FoldableState.parseIntClamped(rawWidth, DEFAULT_WIDTH_PERCENT, 50, 100);
        anchorUnfolded = FoldableState.getBooleanPref(ANCHOR_PREF_KEY, false);
    }
}
