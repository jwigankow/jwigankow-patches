package dev.jwigankow.patches.extension.sync;

import android.app.Activity;

@SuppressWarnings("unused")
public final class UnfoldedFontSizePatch {

    public static final String PREF_KEY = "foldable_font_size";
    private static final int UNSET = -1;

    private static volatile int foldedFontSize = 1;
    private static volatile int unfoldedFontSize = UNSET;
    private static volatile boolean lastSyncedUnfolded;
    private static volatile boolean hasSynced;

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
                return unfoldedFontSize >= 0 && unfoldedFontSize != foldedFontSize;
            }
        });
    }

    private UnfoldedFontSizePatch() {
    }

    public static void ensureRegistered() {
        // Triggers static initializer.
    }

    public static int onLoadedFontSize(int loadedFontSize) {
        foldedFontSize = loadedFontSize;
        lastSyncedUnfolded = FoldableState.isUnfolded();
        hasSynced = true;
        return resolveEffectiveFontSize();
    }

    public static boolean needsFontSync() {
        return FoldableState.isFoldableDevice()
                && unfoldedFontSize >= 0
                && (!hasSynced || lastSyncedUnfolded != FoldableState.isUnfolded());
    }

    public static int syncFontSize(int currentFontSize) {
        lastSyncedUnfolded = FoldableState.isUnfolded();
        hasSynced = true;
        return resolveEffectiveFontSize();
    }

    private static int resolveEffectiveFontSize() {
        if (FoldableState.isFoldableDevice()
                && FoldableState.isUnfolded()
                && unfoldedFontSize >= 0) {
            return unfoldedFontSize;
        }
        return foldedFontSize;
    }

    private static void reload() {
        String raw = FoldableState.getStringPref(PREF_KEY, String.valueOf(UNSET));
        unfoldedFontSize = FoldableState.parseIntClamped(raw, UNSET, UNSET, 6);
        hasSynced = false;
    }
}
