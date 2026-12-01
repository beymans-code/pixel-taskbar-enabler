package dev.beyman.pixeltaskbarenabler.ui;

import androidx.annotation.LayoutRes;
import androidx.annotation.StringRes;

import dev.beyman.pixeltaskbarenabler.R;

/**
 * Base settings categories shown on the home screen and opened as dedicated sub-pages.
 */
public enum SettingsCategory {
    TASKBAR(R.string.taskbar_settings, R.layout.content_category_taskbar),
    RECENTS(R.string.recents_settings, R.layout.content_category_recents),
    BUBBLES(R.string.bubbles_settings, R.layout.content_category_bubbles),
    BUBBLE_LAUNCHER(R.string.bubble_launcher_settings, R.layout.content_category_bubble_launcher);

    @StringRes
    public final int titleRes;

    @LayoutRes
    public final int contentLayoutRes;

    SettingsCategory(@StringRes int titleRes, @LayoutRes int contentLayoutRes) {
        this.titleRes = titleRes;
        this.contentLayoutRes = contentLayoutRes;
    }
}
