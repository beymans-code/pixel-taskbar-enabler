package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui;

import android.annotation.SuppressLint;
import android.content.Context;

import dev.beyman.pixeltaskbarenabler.xposed.XposedModPack;
import dev.beyman.pixeltaskbarenabler.xposed.annotations.SystemUiModPack;
import dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods.AllAppsOverflowMod;
import dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods.BubbleStyleMod;
import dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods.ReverseBubbleLayoutMod;
import dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods.DismissPositionMod;
import io.github.libxposed.api.XposedModuleInterface;

@SystemUiModPack
public class SystemUiActivator extends XposedModPack {

    public SystemUiActivator(Context context) {
        super(context);
    }

    @Override
    public void onPreferenceUpdated(String... Key) {
        // Handle preferences if needed
    }

    @SuppressLint("DiscouragedApi")
    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageReadyParam PRParam) throws Throwable {
        if (dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs == null) return;

        String taskBarMode = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getString(
                "taskBarMode", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("taskBarMode"));
        if (!"1".equals(taskBarMode)) return;

        boolean enableReverseBubble = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getBoolean(
                "enable_reverse_bubble", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("enable_reverse_bubble"));
        boolean overflowAllApps = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getBoolean(
                "overflow_all_apps", dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("overflow_all_apps"));

        if (overflowAllApps) {
            new AllAppsOverflowMod().applyHooks();
        }

        if (enableReverseBubble) {
            ReverseBubbleLayoutMod reverseBubbleLayoutMod = new ReverseBubbleLayoutMod(mContext);
            reverseBubbleLayoutMod.applyHooks();

            DismissPositionMod dismissPositionMod = new DismissPositionMod(mContext);
            dismissPositionMod.applyHooks();
        }

        new BubbleStyleMod(overflowAllApps).applyHooks();
    }
}
