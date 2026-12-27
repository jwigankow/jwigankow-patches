package dev.jwigankow.patches.extension.sync;

import android.content.Context;
import android.os.Bundle;

import java.util.ArrayList;

@SuppressWarnings("unused")
public class FoldableSettingsFragment extends pa.d {

    public static final int SCREEN_ID = 9000;
    private static final String XML_NAME = "cat_foldable";
    private static final String TITLE = "Foldable";
    private static final String ICON_NAME = "outline_devices_24";

    private static final ArrayList<Object> SEARCH_ENTRIES = new ArrayList<>();

    public static pa.d screenFor(int screenId, String highlight) {
        if (screenId != SCREEN_ID) {
            return null;
        }
        FoldableSettingsFragment fragment = new FoldableSettingsFragment();
        if (highlight != null && !highlight.isEmpty()) {
            Bundle args = new Bundle();
            args.putString(pa.d.B0, highlight);
            fragment.a3(args);
        }
        return fragment;
    }

    public static String titleFor(int screenId) {
        return screenId == SCREEN_ID ? TITLE : null;
    }

    public static int getFoldableXmlResId() {
        Context ctx = FoldableState.getAppContext();
        if (ctx == null) {
            return 0;
        }
        return ctx.getResources().getIdentifier(XML_NAME, "xml", ctx.getPackageName());
    }

    public static int getFoldableIconResId() {
        Context ctx = FoldableState.getAppContext();
        if (ctx == null) {
            return 0;
        }
        return ctx.getResources().getIdentifier(ICON_NAME, "drawable", ctx.getPackageName());
    }

    public static ArrayList<?> prepareSearchEntries() {
        SEARCH_ENTRIES.clear();
        return SEARCH_ENTRIES;
    }

    public static ArrayList<?> getSearchEntries() {
        return SEARCH_ENTRIES;
    }

    @Override
    public void C3(Bundle state, String rootKey) {
        int xmlId = getFoldableXmlResId();
        if (xmlId != 0) {
            t3(xmlId);
        }
        super.C3(state, rootKey);
    }
}
