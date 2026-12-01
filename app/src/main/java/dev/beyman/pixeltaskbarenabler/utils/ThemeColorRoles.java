package dev.beyman.pixeltaskbarenabler.utils;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;

/**
 * Semantic Material You color roles shared between the settings UI and Xposed hooks so a picked
 * theme color automatically adapts between Dark and Light modes and wallpaper theme changes.
 */
public final class ThemeColorRoles {

    public static final class Role {
        public final String id;
        public final int darkRes;
        public final int lightRes;

        Role(String id, int darkRes, int lightRes) {
            this.id = id;
            this.darkRes = darkRes;
            this.lightRes = lightRes;
        }
    }

    public static final String ROLE_PRIMARY_SURFACE = "PRIMARY_SURFACE";
    public static final String ROLE_ON_SURFACE = "ON_SURFACE";
    public static final String ROLE_BACKDROP_ACCENT = "BACKDROP_ACCENT";

    public static final Role[] ROLES = new Role[]{
            new Role(ROLE_PRIMARY_SURFACE, android.R.color.system_accent1_800, android.R.color.system_primary_dark),
            new Role("PRIMARY", android.R.color.system_primary_dark, android.R.color.system_primary_light),
            new Role("PRIMARY_CONTAINER", android.R.color.system_primary_container_dark, android.R.color.system_primary_container_light),
            new Role("ON_PRIMARY", android.R.color.system_on_primary_dark, android.R.color.system_on_primary_light),
            new Role("SECONDARY", android.R.color.system_secondary_dark, android.R.color.system_secondary_light),
            new Role("SECONDARY_CONTAINER", android.R.color.system_secondary_container_dark, android.R.color.system_secondary_container_light),
            new Role("TERTIARY", android.R.color.system_tertiary_dark, android.R.color.system_tertiary_light),
            new Role("TERTIARY_CONTAINER", android.R.color.system_tertiary_container_dark, android.R.color.system_tertiary_container_light),
            new Role("BACKGROUND", android.R.color.system_background_dark, android.R.color.system_background_light),
            new Role("SURFACE_CONTAINER", android.R.color.system_surface_container_high_dark, android.R.color.system_surface_container_high_light),
            new Role(ROLE_ON_SURFACE, android.R.color.system_on_surface_dark, android.R.color.system_on_surface_light),
            new Role(ROLE_BACKDROP_ACCENT, android.R.color.system_accent1_200, android.R.color.system_accent1_800)
    };

    private ThemeColorRoles() {
    }

    public static boolean isSystemDark() {
        return (Resources.getSystem().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    public static Role findRole(String id) {
        if (id == null || id.isEmpty()) return null;
        for (Role r : ROLES) {
            if (r.id.equals(id)) return r;
        }
        return null;
    }

    /** Resolves 0xFFRRGGBB for a role in the given dark/light mode, or fallbackArgb if role is empty/unknown. */
    public static int resolveOpaqueRgb(Context context, String roleId, boolean dark, int fallbackArgb) {
        Role role = findRole(roleId);
        if (role != null) {
            try {
                int c = context.getColor(dark ? role.darkRes : role.lightRes);
                return 0xFF000000 | (c & 0x00FFFFFF);
            } catch (Throwable ignored) {
            }
        }
        return 0xFF000000 | (fallbackArgb & 0x00FFFFFF);
    }

    /** Resolves ARGB keeping the alpha channel of storedArgb while replacing RGB when roleId is valid. */
    public static int resolveArgb(Context context, String roleId, boolean dark, int storedArgb) {
        int alpha = (storedArgb >>> 24) & 0xFF;
        int rgb = resolveOpaqueRgb(context, roleId, dark, storedArgb) & 0x00FFFFFF;
        return (alpha << 24) | rgb;
    }
}
