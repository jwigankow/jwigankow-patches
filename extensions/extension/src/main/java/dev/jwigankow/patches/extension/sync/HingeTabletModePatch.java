package dev.jwigankow.patches.extension.sync;

import android.app.Activity;

@SuppressWarnings("unused")
public final class HingeTabletModePatch {

    public static final String PREF_KEY = "foldable_dual_pane_unfolded";
    private static volatile boolean dualPaneUnfolded;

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
                return dualPaneUnfolded || FoldableState.getBooleanPref("tablet_foldable", false);
            }
        });
    }

    private HingeTabletModePatch() {
    }

    public static void ensureRegistered() {
        // Triggers static initializer.
    }

    public static boolean shouldEnableDualPaneUnfolded(boolean tabletModeActive) {
        return tabletModeActive
                && FoldableState.isFoldableDevice()
                && FoldableState.isUnfolded()
                && dualPaneUnfolded;
    }

    private static void reload() {
        dualPaneUnfolded = FoldableState.getBooleanPref(PREF_KEY, false);
    }
}
