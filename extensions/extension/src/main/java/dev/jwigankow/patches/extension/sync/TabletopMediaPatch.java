package dev.jwigankow.patches.extension.sync;

import android.view.View;
import android.view.ViewGroup;

@SuppressWarnings("unused")
public final class TabletopMediaPatch {

    public static final String PREF_KEY = "foldable_tabletop_media";
    private static volatile boolean enabled = true;

    static {
        FoldableState.registerFoldableSettingKey(PREF_KEY);
        FoldableState.registerSettingsReloadListener(new Runnable() {
            @Override
            public void run() {
                reload();
            }
        });
    }

    private TabletopMediaPatch() {
    }

    public static void ensureRegistered() {
        // Triggers static initializer.
    }

    public static void attach(final View rootView) {
        if (rootView == null || !FoldableState.isFoldableDevice()) {
            return;
        }
        reload();
        int imageContentId = rootView.getResources().getIdentifier(
                "image_content", "id", rootView.getContext().getPackageName());
        if (imageContentId == 0) {
            return;
        }
        final View imageContent = rootView.findViewById(imageContentId);
        if (imageContent == null) {
            return;
        }

        final FoldableState.PostureListener listener = new FoldableState.PostureListener() {
            @Override
            public void onPostureChanged(boolean unfolded, boolean tabletop, float angle) {
                updateLayout(rootView, imageContent);
            }
        };

        rootView.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if ((bottom - top) != (oldBottom - oldTop)) {
                    updateLayout(rootView, imageContent);
                }
            }
        });

        rootView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                FoldableState.addPostureListener(listener);
                updateLayout(rootView, imageContent);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                FoldableState.removePostureListener(listener);
            }
        });

        if (rootView.isAttachedToWindow()) {
            FoldableState.addPostureListener(listener);
            updateLayout(rootView, imageContent);
        }
    }

    private static void updateLayout(View rootView, View imageContent) {
        ViewGroup.LayoutParams raw = imageContent.getLayoutParams();
        if (!(raw instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) raw;
        int rootHeight = rootView.getHeight();
        boolean active = enabled && FoldableState.isTabletop() && rootHeight > 0;
        int targetBottomMargin = active ? (rootHeight / 2) : 0;
        if (lp.bottomMargin != targetBottomMargin) {
            lp.bottomMargin = targetBottomMargin;
            imageContent.setLayoutParams(lp);
        }
    }

    private static void reload() {
        enabled = FoldableState.getBooleanPref(PREF_KEY, true);
    }
}
