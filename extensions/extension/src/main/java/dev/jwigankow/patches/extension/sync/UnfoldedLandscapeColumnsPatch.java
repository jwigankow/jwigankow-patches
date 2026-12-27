package dev.jwigankow.patches.extension.sync;

import android.app.Activity;

@SuppressWarnings("unused")
public final class UnfoldedLandscapeColumnsPatch {

    public static final String PREF_KEY = "foldable_columns_landscape";
    private static final int DEFAULT_COLUMNS = 0; // 0 = same as landscape
    private static final int MIN_COLUMNS = 0;
    private static final int MAX_COLUMNS = 5;

    private static volatile int unfoldedLandscapeColumns = DEFAULT_COLUMNS;
    private static volatile int landscapeColumns = 1;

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
                return isLandscape
                        && unfoldedLandscapeColumns > 0
                        && unfoldedLandscapeColumns != landscapeColumns;
            }
        });
    }

    private UnfoldedLandscapeColumnsPatch() {
    }

    public static void ensureRegistered() {
        // Triggers static initializer.
    }

    public static int getLandscapeColumns(int defaultLandscapeColumns) {
        landscapeColumns = defaultLandscapeColumns;
        if (FoldableState.isFoldableDevice()
                && FoldableState.isUnfolded()
                && unfoldedLandscapeColumns > 0) {
            return unfoldedLandscapeColumns;
        }
        return defaultLandscapeColumns;
    }

    public static void setLandscapeColumns(int columns) {
        landscapeColumns = columns;
    }

    public static void onUnfoldedLandscapeColumnsChanged(Object newValue) {
        unfoldedLandscapeColumns = FoldableState.parseIntClamped(
                newValue, DEFAULT_COLUMNS, MIN_COLUMNS, MAX_COLUMNS);
    }

    public static void onLandscapeColumnsChanged(Object newValue) {
        landscapeColumns = FoldableState.parseIntClamped(newValue, landscapeColumns, 1, MAX_COLUMNS);
    }

    private static void reload() {
        String raw = FoldableState.getStringPref(PREF_KEY, String.valueOf(DEFAULT_COLUMNS));
        unfoldedLandscapeColumns = FoldableState.parseIntClamped(
                raw, DEFAULT_COLUMNS, MIN_COLUMNS, MAX_COLUMNS);
    }
}
