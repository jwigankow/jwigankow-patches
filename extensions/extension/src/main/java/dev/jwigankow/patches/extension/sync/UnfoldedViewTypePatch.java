package dev.jwigankow.patches.extension.sync;

import android.app.Activity;

@SuppressWarnings("unused")
public final class UnfoldedViewTypePatch {

    public static final String PREF_KEY = "foldable_view_type";
    private static final int UNSET = -1;

    private static volatile int unfoldedViewType = UNSET;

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
                return unfoldedViewType >= 0;
            }
        });
    }

    private UnfoldedViewTypePatch() {
    }

    public static void ensureRegistered() {
        // Triggers static initializer.
    }

    public static int resolveViewType(int currentViewType) {
        if (FoldableState.isFoldableDevice()
                && FoldableState.isUnfolded()
                && unfoldedViewType >= 0) {
            return unfoldedViewType;
        }
        return currentViewType;
    }

    private static void reload() {
        String raw = FoldableState.getStringPref(PREF_KEY, String.valueOf(UNSET));
        unfoldedViewType = FoldableState.parseIntClamped(raw, UNSET, UNSET, 5);
    }
}
