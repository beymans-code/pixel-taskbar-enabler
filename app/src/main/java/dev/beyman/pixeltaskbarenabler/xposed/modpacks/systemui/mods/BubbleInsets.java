package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods;

import android.content.Context;
import android.util.TypedValue;

/** Insets of the all apps bubble window. */
public final class BubbleInsets {
    /** Gap between the all apps window edges (top and sides) and its search field. */
    public static final int CONTENT_INSET_DP = 16;

    private BubbleInsets() {
    }

    public static int contentInset(Context context) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, CONTENT_INSET_DP,
                context.getResources().getDisplayMetrics()));
    }
}
