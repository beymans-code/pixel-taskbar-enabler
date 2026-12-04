package dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.mods;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.view.Display;
import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.WeakHashMap;

import dev.beyman.pixeltaskbarenabler.Constants;
import dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.TaskbarSettings;
import dev.beyman.pixeltaskbarenabler.xposed.utils.reflection.ReflectedClass;
import dev.beyman.pixeltaskbarenabler.xposed.utils.toolkit.Logger;
import io.github.libxposed.api.XposedInterface;

import static de.robv.android.xposed.XposedHelpers.findField;
import static de.robv.android.xposed.XposedHelpers.findMethodExact;

/** Hides the action row and moves the carousel using the geometry shared with Quickstep. */
final class MobileRecentsActions {
    private static final int HIDDEN_BY_PREFERENCE = 1 << 28;
    private static final int CARD_OFFSET_DP = 24;
    private static final int TASKBAR_CLEARANCE_DP = 148;
    private final TaskbarSettings settings;
    private final Class<?> launcher, launcherInterface;
    private final Method getContainer, getCreatedContainer, setHidden, clearAlpha, setClearAlpha;
    private final Method onLayout, calculateTaskSize, recentsTaskSize, simulatorTaskSize;
    private final Field actions, clearAll, hiddenFlags, profileProperties, heightPx;
    private final WeakHashMap<View, Float> clearAlphaByButton = new WeakHashMap<>();

    static void install(Context context, TaskbarSettings settings, Class<?> recents, Class<?> baseContainer) {
        if (Build.VERSION.SDK_INT != 37 || recents == null || baseContainer == null) return;
        try {
            if (context.getPackageManager().getPackageInfo(Constants.LAUNCHER_PACKAGE, 0)
                    .getLongVersionCode() != 907) return;
            new MobileRecentsActions(settings, recents, baseContainer).installHooks();
        } catch (ReflectiveOperationException | PackageManager.NameNotFoundException
                 | RuntimeException | LinkageError unavailable) {
            Logger.log("Mobile Recents actions option unavailable", unavailable);
        }
    }

    private MobileRecentsActions(TaskbarSettings settings, Class<?> recents, Class<?> baseContainer)
            throws ReflectiveOperationException {
        this.settings = settings;
        ClassLoader loader = recents.getClassLoader();
        launcher = Class.forName("com.android.launcher3.Launcher", false, loader);
        launcherInterface = Class.forName("com.android.quickstep.LauncherActivityInterface", false, loader);
        Class<?> profile = Class.forName("com.android.launcher3.DeviceProfile", false, loader);
        Class<?> orientation = Class.forName("com.android.quickstep.orientation.RecentsPagedOrientationHandler", false, loader);
        Class<?> simulator = Class.forName("com.android.quickstep.util.TaskViewSimulator", false, loader);
        profileProperties = findField(profile, "mDeviceProperties");
        heightPx = findField(profileProperties.getType(), "heightPx");
        getContainer = findMethodExact(recents, "getContainer");
        getCreatedContainer = findMethodExact(baseContainer, "getCreatedContainer");
        actions = findField(recents, "mActionsView");
        clearAll = findField(recents, "mClearAllButton");
        hiddenFlags = findField(actions.getType(), "mHiddenFlags");
        setHidden = findMethodExact(actions.getType(), "updateHiddenFlags", int.class, boolean.class);
        clearAlpha = findMethodExact(clearAll.getType(), "getVisibilityAlpha");
        setClearAlpha = findMethodExact(clearAll.getType(), "setVisibilityAlpha", float.class);
        onLayout = findMethodExact(recents, "onLayout", boolean.class, int.class, int.class, int.class, int.class);
        calculateTaskSize = findMethodExact(baseContainer, "calculateTaskSize",
                Context.class, profile, Rect.class, orientation);
        recentsTaskSize = findMethodExact(recents, "getTaskSize", Rect.class);
        simulatorTaskSize = findMethodExact(simulator, "calculateTaskSize");
    }

    private void installHooks() {
        // Both the carousel and its app-window simulator must see the adjusted task bounds.
        ReflectedClass.deoptimize(recentsTaskSize);
        ReflectedClass.deoptimize(simulatorTaskSize);

        var hooks = new ArrayList<XposedInterface.HookHandle>();
        try {
            hooks.addAll(ReflectedClass.of(setClearAlpha.getDeclaringClass()).before(setClearAlpha).run(param -> {
                View button = (View) param.thisObject;
                if (!clearAlphaByButton.containsKey(button)) return;
                clearAlphaByButton.put(button, (Float) param.args[0]);
                param.args[0] = 0f;
            }));
            hooks.addAll(ReflectedClass.of(onLayout.getDeclaringClass()).after(onLayout).run(param -> {
                try {
                    updateButtons(param.thisObject);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                    Logger.log("Could not update the Mobile Recents action row", unavailable);
                }
            }));
            hooks.addAll(ReflectedClass.of(calculateTaskSize.getDeclaringClass()).after(calculateTaskSize).run(param -> {
                if (!enabled()) return;
                try {
                    Object owner = param.args[0];
                    if (!launcher.isInstance(owner) && launcherInterface.isInstance(param.thisObject)) {
                        owner = getCreatedContainer.invoke(param.thisObject);
                    }
                    if (!supportsLayout(owner) || !(param.args[2] instanceof Rect task) || task.isEmpty()) return;
                    Object device = profileProperties.get(param.args[1]);
                    if (device == null) return;
                    float density = ((Context) owner).getResources().getDisplayMetrics().density;
                    int free = heightPx.getInt(device) - Math.round(TASKBAR_CLEARANCE_DP * density) - task.bottom;
                    task.offset(0, Math.max(0, Math.min(Math.round(CARD_OFFSET_DP * density), free)));
                } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                    Logger.log("Could not adjust Mobile Recents task bounds", unavailable);
                }
            }));
        } catch (RuntimeException | LinkageError unavailable) {
            hooks.forEach(XposedInterface.HookHandle::unhook);
            throw unavailable;
        }
    }

    private boolean enabled() {
        return settings.taskbarMode == TaskbarSettings.TASKBAR_ON
                && settings.mobileRecents && settings.hideMobileRecentsActions;
    }

    private boolean supportsLayout(Object owner) {
        if (!launcher.isInstance(owner)) return false;
        Context context = (Context) owner;
        Display display = context.getDisplay();
        Configuration config = context.getResources().getConfiguration();
        return display != null && display.getDisplayId() == Display.DEFAULT_DISPLAY
                && config.orientation == Configuration.ORIENTATION_PORTRAIT
                && config.smallestScreenWidthDp > 0 && config.smallestScreenWidthDp < 600;
    }

    private void updateButtons(Object recents) throws ReflectiveOperationException {
        Object owner = getContainer.invoke(recents);
        if (!launcher.isInstance(owner)) return;
        boolean hide = enabled() && supportsLayout(owner);
        Object row = actions.get(recents);
        if (row != null && ((hiddenFlags.getInt(row) & HIDDEN_BY_PREFERENCE) != 0) != hide) {
            setHidden.invoke(row, HIDDEN_BY_PREFERENCE, hide);
        }
        if (!(clearAll.get(recents) instanceof View button)) return;
        if (hide && !clearAlphaByButton.containsKey(button)) {
            float previous = (Float) clearAlpha.invoke(button);
            setClearAlpha.invoke(button, 0f);
            clearAlphaByButton.put(button, previous);
        } else if (!hide) {
            Float previous = clearAlphaByButton.remove(button);
            if (previous != null) setClearAlpha.invoke(button, previous);
        }
    }
}
