package dev.jwigankow.patches.extension.sync;

import android.app.Activity;

@SuppressWarnings("unused")
public final class FoldableColumnsPatch {

    public static final String PREF_KEY = "post_columns_unfolded";
    private static final int DEFAULT_COLUMNS = 2;
    private static final int MIN_COLUMNS = 1;
    private static final int MAX_COLUMNS = 5;

    private static volatile int unfoldedColumns = DEFAULT_COLUMNS;
    private static volatile int portraitColumns = 1;

    static {
        FoldableState.registerFoldableSettingKey(PREF_KEY);
        FoldableState.registerSettingsReloadListener(new Runnable() {
            @Override
            public void run() {
                reload();
            }
        });
        FoldableState.registerRecreateCondition(new FoldableState.RecreateCondition() {
            @Override
            public boolean shouldRecreate(Activity activity, boolean isLandscape) {
                return !isLandscape && unfoldedColumns != portraitColumns;
            }
        });
    }

    private FoldableColumnsPatch() {
    }

    public static void ensureRegistered() {
        // Triggers static initializer.
    }

    public static boolean shouldUseUnfoldedColumns() {
        return FoldableState.isFoldableDevice() && FoldableState.isUnfolded();
    }

    public static int getUnfoldedColumns() {
        return unfoldedColumns;
    }

    public static void setPortraitColumns(int columns) {
        portraitColumns = columns;
    }

    public static int onUnfoldedColumnsChanged(Object newValue) {
        int parsed = FoldableState.parseIntClamped(newValue, DEFAULT_COLUMNS, MIN_COLUMNS, MAX_COLUMNS);
        unfoldedColumns = parsed;
        return parsed;
    }

    public static void onPortraitColumnsChanged(Object newValue) {
        portraitColumns = FoldableState.parseIntClamped(newValue, portraitColumns, MIN_COLUMNS, MAX_COLUMNS);
    }

    private static void reload() {
        String raw = FoldableState.getStringPref(PREF_KEY, String.valueOf(DEFAULT_COLUMNS));
        unfoldedColumns = FoldableState.parseIntClamped(raw, DEFAULT_COLUMNS, MIN_COLUMNS, MAX_COLUMNS);
    }
}
