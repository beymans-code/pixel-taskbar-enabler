package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods;

import android.content.Context;
import android.util.TypedValue;

/** Insets shared by every bubble window, so app bubbles and the all apps window look the same. */
public final class BubbleInsets {
    /** Gap between the top edge of a bubble window and its content (also the all apps field gaps). */
    public static final int CONTENT_INSET_DP = 16;

    private BubbleInsets() {
    }

    public static int contentInset(Context context) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, CONTENT_INSET_DP,
                context.getResources().getDisplayMetrics()));
    }
}
