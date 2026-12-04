package dev.beyman.pixeltaskbarenabler.ui;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import dev.beyman.pixeltaskbarenabler.utils.DefaultSettings;

/**
 * Immutable snapshot of all user-configurable module settings.
 */
public final class SettingsState {

    public final String taskBarMode;
    public final boolean mobileRecents;
    public final boolean hideMobileRecentsActions;
    public final int taskbarScale;
    public final int gridHeaderScale;
    public final int mobileHeaderScale;
    public final int taskbarIconCount;
    public final boolean taskbarAllAppsLeft;
    public final boolean reverseBubble;
    public final boolean bubbleOverflowLeft;
    public final String dismissPosition;
    public final boolean overflowAllApps;
    public final int backdropOpacity;
    public final boolean backdropBlur;
    public final int backdropBlurRadius;
    public final int allAppsBlurRadius;
    public final boolean customBackdropColorEnabled;
    public final int customBackdropColor;
    public final boolean customAllAppsColorEnabled;
    public final int customAllAppsColor;
    public final boolean customAllAppsTextColorEnabled;
    public final int customAllAppsTextColor;
    public final String customBackdropColorRole;
    public final String customAllAppsColorRole;
    public final String customAllAppsTextColorRole;

    public SettingsState(
            String taskBarMode,
            boolean mobileRecents,
            boolean hideMobileRecentsActions,
            int taskbarScale,
            int gridHeaderScale,
            int mobileHeaderScale,
            int taskbarIconCount,
            boolean taskbarAllAppsLeft,
            boolean reverseBubble,
            boolean bubbleOverflowLeft,
            String dismissPosition,
            boolean overflowAllApps,
            int backdropOpacity,
            boolean backdropBlur,
            int backdropBlurRadius,
            int allAppsBlurRadius,
            boolean customBackdropColorEnabled,
            int customBackdropColor,
            boolean customAllAppsColorEnabled,
            int customAllAppsColor,
            boolean customAllAppsTextColorEnabled,
            int customAllAppsTextColor,
            String customBackdropColorRole,
            String customAllAppsColorRole,
            String customAllAppsTextColorRole) {
        this.taskBarMode = taskBarMode != null ? taskBarMode : "0";
        this.mobileRecents = mobileRecents;
        this.hideMobileRecentsActions = hideMobileRecentsActions;
        this.taskbarScale = taskbarScale;
        this.gridHeaderScale = gridHeaderScale;
        this.mobileHeaderScale = mobileHeaderScale;
        this.taskbarIconCount = taskbarIconCount;
        this.taskbarAllAppsLeft = taskbarAllAppsLeft;
        this.reverseBubble = reverseBubble;
        this.bubbleOverflowLeft = bubbleOverflowLeft;
        this.dismissPosition = dismissPosition != null ? dismissPosition : DefaultSettings.getString("dismiss_position");
        this.overflowAllApps = overflowAllApps;
        this.backdropOpacity = backdropOpacity;
        this.backdropBlur = backdropBlur;
        this.backdropBlurRadius = backdropBlurRadius;
        this.allAppsBlurRadius = allAppsBlurRadius;
        this.customBackdropColorEnabled = customBackdropColorEnabled;
        this.customBackdropColor = customBackdropColor;
        this.customAllAppsColorEnabled = customAllAppsColorEnabled;
        this.customAllAppsColor = customAllAppsColor;
        this.customAllAppsTextColorEnabled = customAllAppsTextColorEnabled;
        this.customAllAppsTextColor = customAllAppsTextColor;
        this.customBackdropColorRole = customBackdropColorRole != null ? customBackdropColorRole : "";
        this.customAllAppsColorRole = customAllAppsColorRole != null ? customAllAppsColorRole : "";
        this.customAllAppsTextColorRole = customAllAppsTextColorRole != null ? customAllAppsTextColorRole : "";
    }

    /**
     * Reads setting values from the given {@link SharedPreferences} using {@link DefaultSettings} fallbacks.
     */
    @NonNull
    public static SettingsState readFromPrefs(@NonNull SharedPreferences prefs) {
        return new SettingsState(
                prefs.getString("taskBarMode", DefaultSettings.getString("taskBarMode")),
                prefs.getBoolean("mobile_recents", DefaultSettings.getBoolean("mobile_recents")),
                prefs.getBoolean("hide_mobile_recents_actions", DefaultSettings.getBoolean("hide_mobile_recents_actions")),
                prefs.getInt("taskbar_scale", DefaultSettings.getInt("taskbar_scale")),
                prefs.getInt("grid_header_scale", DefaultSettings.getInt("grid_header_scale")),
                prefs.getInt("mobile_header_scale", DefaultSettings.getInt("mobile_header_scale")),
                prefs.getInt("taskbar_icon_count", DefaultSettings.getInt("taskbar_icon_count")),
                prefs.getBoolean("taskbar_all_apps_left", DefaultSettings.getBoolean("taskbar_all_apps_left")),
                prefs.getBoolean("enable_reverse_bubble", DefaultSettings.getBoolean("enable_reverse_bubble")),
                prefs.getBoolean("bubble_overflow_left", DefaultSettings.getBoolean("bubble_overflow_left")),
                prefs.getString("dismiss_position", DefaultSettings.getString("dismiss_position")),
                prefs.getBoolean("overflow_all_apps", DefaultSettings.getBoolean("overflow_all_apps")),
                prefs.getInt("bubble_backdrop_opacity", DefaultSettings.getInt("bubble_backdrop_opacity")),
                prefs.getBoolean("bubble_backdrop_blur", DefaultSettings.getBoolean("bubble_backdrop_blur")),
                prefs.getInt("bubble_backdrop_blur_radius", DefaultSettings.getInt("bubble_backdrop_blur_radius")),
                prefs.getInt("all_apps_blur_radius", DefaultSettings.getInt("all_apps_blur_radius")),
                prefs.getBoolean("bubble_backdrop_custom_color_enabled", DefaultSettings.getBoolean("bubble_backdrop_custom_color_enabled")),
                prefs.getInt("bubble_backdrop_custom_color", DefaultSettings.getInt("bubble_backdrop_custom_color")),
                prefs.getBoolean("all_apps_custom_color_enabled", DefaultSettings.getBoolean("all_apps_custom_color_enabled")),
                prefs.getInt("all_apps_custom_color", DefaultSettings.getInt("all_apps_custom_color")),
                prefs.getBoolean("all_apps_custom_text_color_enabled", DefaultSettings.getBoolean("all_apps_custom_text_color_enabled")),
                prefs.getInt("all_apps_custom_text_color", DefaultSettings.getInt("all_apps_custom_text_color")),
                prefs.getString("bubble_backdrop_custom_color_role", DefaultSettings.getString("bubble_backdrop_custom_color_role")),
                prefs.getString("all_apps_custom_color_role", DefaultSettings.getString("all_apps_custom_color_role")),
                prefs.getString("all_apps_custom_text_color_role", DefaultSettings.getString("all_apps_custom_text_color_role"))
        );
    }

    /**
     * Builds an immutable {@link SettingsState} populated from {@link DefaultSettings}.
     */
    @NonNull
    public static SettingsState defaults() {
        return new SettingsState(
                DefaultSettings.getString("taskBarMode"),
                DefaultSettings.getBoolean("mobile_recents"),
                DefaultSettings.getBoolean("hide_mobile_recents_actions"),
                DefaultSettings.getInt("taskbar_scale"),
                DefaultSettings.getInt("grid_header_scale"),
                DefaultSettings.getInt("mobile_header_scale"),
                DefaultSettings.getInt("taskbar_icon_count"),
                DefaultSettings.getBoolean("taskbar_all_apps_left"),
                DefaultSettings.getBoolean("enable_reverse_bubble"),
                DefaultSettings.getBoolean("bubble_overflow_left"),
                DefaultSettings.getString("dismiss_position"),
                DefaultSettings.getBoolean("overflow_all_apps"),
                DefaultSettings.getInt("bubble_backdrop_opacity"),
                DefaultSettings.getBoolean("bubble_backdrop_blur"),
                DefaultSettings.getInt("bubble_backdrop_blur_radius"),
                DefaultSettings.getInt("all_apps_blur_radius"),
                DefaultSettings.getBoolean("bubble_backdrop_custom_color_enabled"),
                DefaultSettings.getInt("bubble_backdrop_custom_color"),
                DefaultSettings.getBoolean("all_apps_custom_color_enabled"),
                DefaultSettings.getInt("all_apps_custom_color"),
                DefaultSettings.getBoolean("all_apps_custom_text_color_enabled"),
                DefaultSettings.getInt("all_apps_custom_text_color"),
                DefaultSettings.getString("bubble_backdrop_custom_color_role"),
                DefaultSettings.getString("all_apps_custom_color_role"),
                DefaultSettings.getString("all_apps_custom_text_color_role")
        );
    }

    public boolean isModuleEnabled() {
        return "1".equals(taskBarMode);
    }

    public boolean sameAs(SettingsState o) {
        if (o == null) return false;
        return taskBarMode.equals(o.taskBarMode)
                && mobileRecents == o.mobileRecents
                && hideMobileRecentsActions == o.hideMobileRecentsActions
                && taskbarScale == o.taskbarScale
                && gridHeaderScale == o.gridHeaderScale
                && mobileHeaderScale == o.mobileHeaderScale
                && taskbarIconCount == o.taskbarIconCount
                && taskbarAllAppsLeft == o.taskbarAllAppsLeft
                && reverseBubble == o.reverseBubble
                && bubbleOverflowLeft == o.bubbleOverflowLeft
                && dismissPosition.equals(o.dismissPosition)
                && overflowAllApps == o.overflowAllApps
                && backdropOpacity == o.backdropOpacity
                && backdropBlur == o.backdropBlur
                && backdropBlurRadius == o.backdropBlurRadius
                && allAppsBlurRadius == o.allAppsBlurRadius
                && customBackdropColorEnabled == o.customBackdropColorEnabled
                && customBackdropColor == o.customBackdropColor
                && customAllAppsColorEnabled == o.customAllAppsColorEnabled
                && customAllAppsColor == o.customAllAppsColor
                && customAllAppsTextColorEnabled == o.customAllAppsTextColorEnabled
                && customAllAppsTextColor == o.customAllAppsTextColor
                && customBackdropColorRole.equals(o.customBackdropColorRole)
                && customAllAppsColorRole.equals(o.customAllAppsColorRole)
                && customAllAppsTextColorRole.equals(o.customAllAppsTextColorRole);
    }

    @NonNull
    public Builder toBuilder() {
        return new Builder(this);
    }

    /**
     * Fluent builder initialized from an existing {@link SettingsState}.
     */
    public static final class Builder {
        private String taskBarMode;
        private boolean mobileRecents;
        private boolean hideMobileRecentsActions;
        private int taskbarScale;
        private int gridHeaderScale;
        private int mobileHeaderScale;
        private int taskbarIconCount;
        private boolean taskbarAllAppsLeft;
        private boolean reverseBubble;
        private boolean bubbleOverflowLeft;
        private String dismissPosition;
        private boolean overflowAllApps;
        private int backdropOpacity;
        private boolean backdropBlur;
        private int backdropBlurRadius;
        private int allAppsBlurRadius;
        private boolean customBackdropColorEnabled;
        private int customBackdropColor;
        private boolean customAllAppsColorEnabled;
        private int customAllAppsColor;
        private boolean customAllAppsTextColorEnabled;
        private int customAllAppsTextColor;
        private String customBackdropColorRole;
        private String customAllAppsColorRole;
        private String customAllAppsTextColorRole;

        private Builder(@NonNull SettingsState source) {
            this.taskBarMode = source.taskBarMode;
            this.mobileRecents = source.mobileRecents;
            this.hideMobileRecentsActions = source.hideMobileRecentsActions;
            this.taskbarScale = source.taskbarScale;
            this.gridHeaderScale = source.gridHeaderScale;
            this.mobileHeaderScale = source.mobileHeaderScale;
            this.taskbarIconCount = source.taskbarIconCount;
            this.taskbarAllAppsLeft = source.taskbarAllAppsLeft;
            this.reverseBubble = source.reverseBubble;
            this.bubbleOverflowLeft = source.bubbleOverflowLeft;
            this.dismissPosition = source.dismissPosition;
            this.overflowAllApps = source.overflowAllApps;
            this.backdropOpacity = source.backdropOpacity;
            this.backdropBlur = source.backdropBlur;
            this.backdropBlurRadius = source.backdropBlurRadius;
            this.allAppsBlurRadius = source.allAppsBlurRadius;
            this.customBackdropColorEnabled = source.customBackdropColorEnabled;
            this.customBackdropColor = source.customBackdropColor;
            this.customAllAppsColorEnabled = source.customAllAppsColorEnabled;
            this.customAllAppsColor = source.customAllAppsColor;
            this.customAllAppsTextColorEnabled = source.customAllAppsTextColorEnabled;
            this.customAllAppsTextColor = source.customAllAppsTextColor;
            this.customBackdropColorRole = source.customBackdropColorRole;
            this.customAllAppsColorRole = source.customAllAppsColorRole;
            this.customAllAppsTextColorRole = source.customAllAppsTextColorRole;
        }

        public Builder taskBarMode(String taskBarMode) {
            this.taskBarMode = taskBarMode;
            return this;
        }

        public Builder mobileRecents(boolean mobileRecents) {
            this.mobileRecents = mobileRecents;
            return this;
        }

        public Builder hideMobileRecentsActions(boolean hideMobileRecentsActions) {
            this.hideMobileRecentsActions = hideMobileRecentsActions;
            return this;
        }

        public Builder taskbarScale(int taskbarScale) {
            this.taskbarScale = taskbarScale;
            return this;
        }

        public Builder gridHeaderScale(int gridHeaderScale) {
            this.gridHeaderScale = gridHeaderScale;
            return this;
        }

        public Builder mobileHeaderScale(int mobileHeaderScale) {
            this.mobileHeaderScale = mobileHeaderScale;
            return this;
        }

        public Builder taskbarIconCount(int taskbarIconCount) {
            this.taskbarIconCount = taskbarIconCount;
            return this;
        }

        public Builder reverseBubble(boolean reverseBubble) {
            this.reverseBubble = reverseBubble;
            return this;
        }

        public Builder dismissPosition(String dismissPosition) {
            this.dismissPosition = dismissPosition;
            return this;
        }

        public Builder overflowAllApps(boolean overflowAllApps) {
            this.overflowAllApps = overflowAllApps;
            return this;
        }

        public Builder backdropOpacity(int backdropOpacity) {
            this.backdropOpacity = backdropOpacity;
            return this;
        }

        public Builder backdropBlur(boolean backdropBlur) {
            this.backdropBlur = backdropBlur;
            return this;
        }

        public Builder backdropBlurRadius(int backdropBlurRadius) {
            this.backdropBlurRadius = backdropBlurRadius;
            return this;
        }

        public Builder allAppsBlurRadius(int allAppsBlurRadius) {
            this.allAppsBlurRadius = allAppsBlurRadius;
            return this;
        }

        public Builder customBackdropColorEnabled(boolean customBackdropColorEnabled) {
            this.customBackdropColorEnabled = customBackdropColorEnabled;
            return this;
        }

        public Builder customBackdropColor(int customBackdropColor) {
            this.customBackdropColor = customBackdropColor;
            return this;
        }

        public Builder customAllAppsColorEnabled(boolean customAllAppsColorEnabled) {
            this.customAllAppsColorEnabled = customAllAppsColorEnabled;
            return this;
        }

        public Builder customAllAppsColor(int customAllAppsColor) {
            this.customAllAppsColor = customAllAppsColor;
            return this;
        }

        public Builder customAllAppsTextColorEnabled(boolean customAllAppsTextColorEnabled) {
            this.customAllAppsTextColorEnabled = customAllAppsTextColorEnabled;
            return this;
        }

        public Builder customAllAppsTextColor(int customAllAppsTextColor) {
            this.customAllAppsTextColor = customAllAppsTextColor;
            return this;
        }

        public Builder customBackdropColorRole(String customBackdropColorRole) {
            this.customBackdropColorRole = customBackdropColorRole;
            return this;
        }

        public Builder customAllAppsColorRole(String customAllAppsColorRole) {
            this.customAllAppsColorRole = customAllAppsColorRole;
            return this;
        }

        public Builder customAllAppsTextColorRole(String customAllAppsTextColorRole) {
            this.customAllAppsTextColorRole = customAllAppsTextColorRole;
            return this;
        }

        public Builder taskbarAllAppsLeft(boolean taskbarAllAppsLeft) {
            this.taskbarAllAppsLeft = taskbarAllAppsLeft;
            return this;
        }

        public Builder bubbleOverflowLeft(boolean bubbleOverflowLeft) {
            this.bubbleOverflowLeft = bubbleOverflowLeft;
            return this;
        }

        @NonNull
        public SettingsState build() {
            return new SettingsState(
                    taskBarMode,
                    mobileRecents,
                    hideMobileRecentsActions,
                    taskbarScale,
                    gridHeaderScale,
                    mobileHeaderScale,
                    taskbarIconCount,
                    taskbarAllAppsLeft,
                    reverseBubble,
                    bubbleOverflowLeft,
                    dismissPosition,
                    overflowAllApps,
                    backdropOpacity,
                    backdropBlur,
                    backdropBlurRadius,
                    allAppsBlurRadius,
                    customBackdropColorEnabled,
                    customBackdropColor,
                    customAllAppsColorEnabled,
                    customAllAppsColor,
                    customAllAppsTextColorEnabled,
                    customAllAppsTextColor,
                    customBackdropColorRole,
                    customAllAppsColorRole,
                    customAllAppsTextColorRole
            );
        }
    }
}
