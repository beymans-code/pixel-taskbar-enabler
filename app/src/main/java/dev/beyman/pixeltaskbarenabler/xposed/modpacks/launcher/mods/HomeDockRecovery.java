package dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.mods;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Looper;
import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import dev.beyman.pixeltaskbarenabler.Constants;
import dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.TaskbarSettings;
import dev.beyman.pixeltaskbarenabler.xposed.utils.reflection.ReflectedClass;
import dev.beyman.pixeltaskbarenabler.xposed.utils.toolkit.Logger;
import io.github.libxposed.api.XposedInterface;

import static de.robv.android.xposed.XposedHelpers.findField;
import static de.robv.android.xposed.XposedHelpers.findMethodExact;

/** Reconciles taskbar visibility if a late gesture callback leaves the launcher hidden. */
final class HomeDockRecovery {
    private static final String LAUNCHER = "com.android.launcher3.";
    private static final int LAUNCHER_VERSION = 907;
    // TaskbarLauncherStateController flags on Pixel Launcher 907.
    private static final int LAUNCHER_VISIBLE = 1;
    private static final int TRANSITION_TO_VISIBLE = 2;
    private static final int AWAKE = 8;

    private final TaskbarSettings settings;
    private final Class<?> quickstep, ui;
    private final Object homeState;
    private final Method focusChanged, stateSetEnd, gestureEnded, visibilityChanged;
    private final Method resumed, stateManager, stable, inTransition, getInteractor;
    private final Method homeIsVisible, homeIsBehindDesktop, updateStateForFlag, applyState;
    private final Field hotseat, interactorUi, stateController, homeVisibility, interactorActivity;
    private final Field flags, destroyed, animatingToLauncher, activeGesture, launcherState;
    private final Field gestureController, stateLauncher, uiLauncher;
    private final Field taskbarControllers, taskbarContext, transientTaskbar;
    private final Set<Object> pending = Collections.newSetFromMap(new WeakHashMap<>());

    static void install(Context context, TaskbarSettings settings) {
        if (Build.VERSION.SDK_INT != 37) return;
        try {
            long version = context.getPackageManager().getPackageInfo(Constants.LAUNCHER_PACKAGE, 0)
                    .getLongVersionCode();
            if (version != LAUNCHER_VERSION) return;
            Class<?> launcher = ReflectedClass.ofIfPossible(LAUNCHER + "Launcher").getClazz();
            if (launcher != null) new HomeDockRecovery(launcher, settings).installHooks();
        } catch (ReflectiveOperationException | PackageManager.NameNotFoundException
                 | RuntimeException | LinkageError unavailable) {
            Logger.log("Home Dock recovery unavailable", unavailable);
        }
    }

    private HomeDockRecovery(Class<?> launcher, TaskbarSettings settings) throws ReflectiveOperationException {
        this.settings = settings;
        ClassLoader loader = launcher.getClassLoader();
        quickstep = Class.forName(LAUNCHER + "uioverrides.QuickstepLauncher", false, loader);
        ui = Class.forName(LAUNCHER + "taskbar.LauncherTaskbarUIController", false, loader);
        Class<?> baseState = Class.forName(LAUNCHER + "statemanager.BaseState", false, loader);
        Class<?> launcherStateClass = Class.forName(LAUNCHER + "LauncherState", false, loader);
        homeState = findField(launcherStateClass, "NORMAL").get(null);

        hotseat = findField(launcher, "mHotseat");
        resumed = launcher.getMethod("hasBeenResumed");
        stateManager = launcher.getMethod("getStateManager");
        stable = stateManager.getReturnType().getMethod("isInStableState", baseState);
        inTransition = stateManager.getReturnType().getMethod("isInTransition");
        getInteractor = quickstep.getMethod("getTaskbarInteractor");
        interactorUi = findField(getInteractor.getReturnType(), "taskbarUIController");

        stateController = findField(ui, "mTaskbarLauncherStateController");
        homeVisibility = findField(ui, "mHomeState");
        homeIsVisible = homeVisibility.getType().getMethod("isHomeVisible");
        homeIsBehindDesktop = homeVisibility.getType().getMethod("isHomeBehindDesktop");
        uiLauncher = findField(ui, "mLauncher");
        Class<?> controller = stateController.getType();
        flags = findField(controller, "mState");
        destroyed = findField(controller, "mIsDestroyed");
        animatingToLauncher = findField(controller, "mIsAnimatingToLauncher");
        activeGesture = findField(controller, "mTaskBarRecentsAnimationListener");
        launcherState = findField(controller, "mLauncherState");
        stateLauncher = findField(controller, "mLauncher");
        interactorActivity = findField(stateLauncher.getType(), "launcher");
        taskbarControllers = findField(controller, "mControllers");
        taskbarContext = findField(taskbarControllers.getType(), "taskbarActivityContext");
        transientTaskbar = findField(taskbarContext.getType(), "mIsTransient");
        updateStateForFlag = controller.getMethod("updateStateForFlag", int.class, boolean.class);
        applyState = controller.getMethod("applyState", long.class, boolean.class);

        focusChanged = findMethodExact(launcher, "onWindowFocusChanged", boolean.class);
        stateSetEnd = findMethodExact(quickstep, "onStateSetEnd", baseState);
        Class<?> gestureListener = activeGesture.getType();
        gestureController = findField(gestureListener, "this$0");
        gestureEnded = findMethodExact(gestureListener, "endGestureStateOverride", boolean.class, boolean.class);
        visibilityChanged = findMethodExact(ui, "onLauncherVisibilityChanged",
                int.class, boolean.class, boolean.class, boolean.class);
    }

    private void installHooks() {
        var hooks = new ArrayList<XposedInterface.HookHandle>();
        try {
            hooks.addAll(ReflectedClass.of(focusChanged.getDeclaringClass()).after(focusChanged).run(param -> {
                if (Boolean.TRUE.equals(param.args[0])) schedule(param.thisObject);
            }));
            hooks.addAll(ReflectedClass.of(quickstep).after(stateSetEnd).run(param -> {
                if (param.args[0] == homeState) schedule(param.thisObject);
            }));
            hooks.addAll(ReflectedClass.of(gestureEnded.getDeclaringClass()).after(gestureEnded).run(param -> {
                if (!canRecover()) return;
                try {
                    Object controller = gestureController.get(param.thisObject);
                    if (needsHome(controller)) scheduleForInteractor(stateLauncher.get(controller));
                } catch (IllegalAccessException e) {
                    Logger.log("Could not check Home after a taskbar gesture", e);
                }
            }));
            hooks.addAll(ReflectedClass.of(ui).after(visibilityChanged).run(param -> {
                if (!canRecover() || !Boolean.TRUE.equals(param.args[1])) return;
                try {
                    if (needsHome(stateController.get(param.thisObject))) {
                        scheduleForInteractor(uiLauncher.get(param.thisObject));
                    }
                } catch (IllegalAccessException e) {
                    Logger.log("Could not check taskbar visibility after returning to Home", e);
                }
            }));
        } catch (RuntimeException | LinkageError unavailable) {
            for (var hook : hooks) {
                try {
                    hook.unhook();
                } catch (RuntimeException | LinkageError cleanupFailure) {
                    unavailable.addSuppressed(cleanupFailure);
                }
            }
            throw unavailable;
        }
    }

    private boolean canRecover() {
        return settings.taskbarMode == TaskbarSettings.TASKBAR_ON && Looper.myLooper() == Looper.getMainLooper();
    }

    private boolean needsHome(Object controller) throws IllegalAccessException {
        if (controller == null || destroyed.getBoolean(controller)) return false;
        return (flags.getInt(controller) & (LAUNCHER_VISIBLE | TRANSITION_TO_VISIBLE | AWAKE)) == AWAKE;
    }

    private void scheduleForInteractor(Object interactor) throws IllegalAccessException {
        if (interactor != null) schedule(interactorActivity.get(interactor));
    }

    private void schedule(Object home) {
        if (!canRecover() || !quickstep.isInstance(home)) return;
        try {
            if (!(hotseat.get(home) instanceof View dock) || !dock.isAttachedToWindow() || !pending.add(home)) return;
            // Home focus and the last recents callback can arrive in either order.
            dock.postOnAnimation(() -> {
                pending.remove(home);
                try {
                    recover(home, dock);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                    Logger.log("Could not restore the Home Dock", e);
                }
            });
        } catch (IllegalAccessException e) {
            Logger.log("Could not find the Home Dock", e);
        }
    }

    private void recover(Object home, View dock) throws ReflectiveOperationException {
        if (!canRecover() || !dock.isAttachedToWindow() || !dock.hasWindowFocus()
                || !Boolean.TRUE.equals(resumed.invoke(home))) return;
        // DeviceProperties is overridden by TaskbarMod, so use the actual display configuration.
        Configuration config = dock.getResources().getConfiguration();
        if (config.orientation != Configuration.ORIENTATION_PORTRAIT
                || config.smallestScreenWidthDp <= 0 || config.smallestScreenWidthDp >= 600) return;
        Object manager = stateManager.invoke(home);
        if (!Boolean.TRUE.equals(stable.invoke(manager, homeState))
                || Boolean.TRUE.equals(inTransition.invoke(manager))) return;

        Object interactor = getInteractor.invoke(home);
        Object controllerUi = interactor == null ? null : interactorUi.get(interactor);
        if (!ui.isInstance(controllerUi)) return;
        Object controller = stateController.get(controllerUi);
        if (!needsHome(controller) || animatingToLauncher.getBoolean(controller)
                || activeGesture.get(controller) != null || launcherState.get(controller) != homeState) return;
        Object controllers = taskbarControllers.get(controller);
        Object context = controllers == null ? null : taskbarContext.get(controllers);
        if (context == null || !transientTaskbar.getBoolean(context)) return;
        Object visibility = homeVisibility.get(controllerUi);
        if (!Boolean.TRUE.equals(homeIsVisible.invoke(visibility))
                || Boolean.TRUE.equals(homeIsBehindDesktop.invoke(visibility))) return;

        updateStateForFlag.invoke(controller, LAUNCHER_VISIBLE, true);
        applyState.invoke(controller, 0L, true);
        Logger.log("Restored the Home Dock after an interrupted gesture");
    }
}
