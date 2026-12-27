package dev.jwigankow.patches.extension.sync;

import android.app.Activity;
import android.widget.GridView;

@SuppressWarnings("unused")
public final class UnfoldedMediaLayoutPatch {

    public static final String GRID_COLUMNS_KEY = "foldable_grid_columns";
    public static final String CARD_PREVIEW_HEIGHT_KEY = "foldable_card_preview_height";
    private static final int DEFAULT_GRID_COLUMNS = 0; // 0 = app default
    private static final int DEFAULT_PREVIEW_HEIGHT_DP = 180;

    private static volatile int unfoldedGridColumns = DEFAULT_GRID_COLUMNS;
    private static volatile int cardPreviewHeightDp = DEFAULT_PREVIEW_HEIGHT_DP;

    static {
        FoldableState.registerFoldableSettingKey(GRID_COLUMNS_KEY);
        FoldableState.registerFoldableSettingKey(CARD_PREVIEW_HEIGHT_KEY);
        FoldableState.registerSettingsReloadListener(new Runnable() {
            @Override
            public void run() {
                reload();
            }
        });
        FoldableState.registerRecreateCondition(new FoldableState.RecreateCondition() {
            @Override
            public boolean shouldRecreate(Activity activity, boolean isLandscape) {
                return unfoldedGridColumns > 0 || cardPreviewHeightDp != DEFAULT_PREVIEW_HEIGHT_DP;
            }
        });
    }

    private UnfoldedMediaLayoutPatch() {
    }

    public static void ensureRegistered() {
        // Triggers static initializer.
    }

    public static int getGridColumns(int defaultColumns) {
        if (FoldableState.isFoldableDevice()
                && FoldableState.isUnfolded()
                && unfoldedGridColumns >= 3) {
            return unfoldedGridColumns;
        }
        return defaultColumns;
    }

    public static void applyGridColumns(GridView gridView) {
        if (gridView == null || !FoldableState.isFoldableDevice() || !FoldableState.isUnfolded()) {
            return;
        }
        int target = getGridColumns(gridView.getNumColumns());
        if (target > 0 && target != gridView.getNumColumns()) {
            gridView.setNumColumns(target);
        }
    }

    public static int getCardPreviewHeightDp(int defaultDp) {
        if (FoldableState.isFoldableDevice()
                && FoldableState.isUnfolded()
                && cardPreviewHeightDp >= DEFAULT_PREVIEW_HEIGHT_DP) {
            return cardPreviewHeightDp;
        }
        return defaultDp;
    }

    private static void reload() {
        String rawCols = FoldableState.getStringPref(GRID_COLUMNS_KEY, String.valueOf(DEFAULT_GRID_COLUMNS));
        int cols = FoldableState.parseIntClamped(rawCols, DEFAULT_GRID_COLUMNS, 0, 8);
        unfoldedGridColumns = cols >= 3 ? cols : 0;

        String rawHeight = FoldableState.getStringPref(
                CARD_PREVIEW_HEIGHT_KEY, String.valueOf(DEFAULT_PREVIEW_HEIGHT_DP));
        cardPreviewHeightDp = FoldableState.parseIntClamped(
                rawHeight, DEFAULT_PREVIEW_HEIGHT_DP, DEFAULT_PREVIEW_HEIGHT_DP, 480);
    }
}
