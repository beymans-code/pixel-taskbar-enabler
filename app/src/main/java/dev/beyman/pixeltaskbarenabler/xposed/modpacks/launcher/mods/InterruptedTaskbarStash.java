package dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.mods;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Looper;
import android.view.Display;
import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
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

/** Finishes an abandoned native auto-stash when its app is still in the foreground. */
final class InterruptedTaskbarStash {
    private static final long IN_APP_AUTO_STASHED = 1L | 256L; // Pixel Launcher 907.
    private final TaskbarSettings settings;
    private final Field activity, dragLayer, destroyed, fullscreenFlags, transientTaskbar;
    private final Field flags, stashed, animator, iconAlpha, alphaValue, controllers, uiController, listenerOwner;
    private final Method inOverview, createStash, applyState, animationEnd;
    private final Set<Object> pending = Collections.newSetFromMap(new WeakHashMap<>());

    static void install(Context context, TaskbarSettings settings, Class<?> stash) {
        if (Build.VERSION.SDK_INT != 37 || stash == null) return;
        try {
            if (context.getPackageManager().getPackageInfo(Constants.LAUNCHER_PACKAGE, 0)
                    .getLongVersionCode() != 907) return;
            new InterruptedTaskbarStash(settings, stash).installHooks(stash);
        } catch (ReflectiveOperationException | PackageManager.NameNotFoundException
                 | RuntimeException | LinkageError unavailable) {
            Logger.log("Interrupted taskbar stash recovery unavailable", unavailable);
        }
    }

    private InterruptedTaskbarStash(TaskbarSettings settings, Class<?> stash) throws ReflectiveOperationException {
        this.settings = settings;
        activity = findField(stash, "mActivity");
        Class<?> owner = activity.getType();
        dragLayer = findField(owner, "mDragLayer");
        destroyed = findField(owner, "mIsDestroyed");
        fullscreenFlags = findField(owner, "mTaskbarFullscreenFlags");
        transientTaskbar = findField(owner, "mIsTransient");
        flags = findField(stash, "mState");
        stashed = findField(stash, "mIsStashed");
        animator = findField(stash, "mAnimator");
        iconAlpha = findField(stash, "mIconAlphaForStash");
        alphaValue = findField(iconAlpha.getType(), "mValue");
        controllers = findField(stash, "mControllers");
        uiController = findField(controllers.getType(), "uiController");
        inOverview = uiController.getType().getMethod("isInOverviewUi");
        createStash = stash.getMethod("createAnimToIsStashed",
                boolean.class, long.class, int.class, boolean.class, String.class);
        applyState = stash.getMethod("applyState", long.class);
        var listener = Class.forName(stash.getName() + "$1", false, stash.getClassLoader());
        listenerOwner = findField(listener, "this$0");
        animationEnd = findMethodExact(listener, "onAnimationEnd", Animator.class);
    }

    private void installHooks(Class<?> stash) {
        Set<XposedInterface.HookHandle> applyHooks = ReflectedClass.of(stash).after(applyState)
                .run(param -> schedule(param.thisObject));
        try {
            ReflectedClass.of(animationEnd.getDeclaringClass()).after(animationEnd).run(param -> {
                try {
                    schedule(listenerOwner.get(param.thisObject));
                } catch (IllegalAccessException unavailable) {
                    Logger.log("Could not locate the interrupted taskbar stash", unavailable);
                }
            });
        } catch (RuntimeException | LinkageError unavailable) {
            applyHooks.forEach(XposedInterface.HookHandle::unhook);
            throw unavailable;
        }
    }

    private boolean enabled() {
        return settings.taskbarMode == TaskbarSettings.TASKBAR_ON && Looper.myLooper() == Looper.getMainLooper();
    }

    private boolean hasResidue(Object controller) throws IllegalAccessException {
        if (controller == null || (flags.getLong(controller) & IN_APP_AUTO_STASHED) != IN_APP_AUTO_STASHED
                || !stashed.getBoolean(controller)) return false;
        Object alpha = iconAlpha.get(controller);
        return alpha != null && alphaValue.getFloat(alpha) > 0f;
    }

    private void schedule(Object controller) {
        if (!enabled()) return;
        try {
            if (!hasResidue(controller)) return;
            Object owner = activity.get(controller);
            if (!(owner instanceof Context context) || !(dragLayer.get(owner) instanceof View layer)
                    || !layer.isAttachedToWindow()) return;
            Configuration config = context.getResources().getConfiguration();
            Display display = context.getDisplay();
            if (display == null || display.getDisplayId() != Display.DEFAULT_DISPLAY
                    || config.orientation != Configuration.ORIENTATION_PORTRAIT
                    || config.smallestScreenWidthDp <= 0 || config.smallestScreenWidthDp >= 600
                    || !pending.add(controller)) return;
            // A canceled animator may be replaced later in the same native call.
            layer.postOnAnimation(() -> {
                try {
                    finishIfAbandoned(controller, owner, layer);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                    Logger.log("Could not finish the interrupted taskbar stash", unavailable);
                } finally {
                    pending.remove(controller);
                }
            });
        } catch (IllegalAccessException | RuntimeException unavailable) {
            Logger.log("Could not check the interrupted taskbar stash", unavailable);
        }
    }

    private void finishIfAbandoned(Object controller, Object owner, View layer) throws ReflectiveOperationException {
        if (!enabled() || !layer.isAttachedToWindow() || destroyed.getBoolean(owner)
                || fullscreenFlags.getInt(owner) != 0 || !transientTaskbar.getBoolean(owner)
                || !hasResidue(controller)) return;
        Object holders = controllers.get(controller);
        Object ui = holders == null ? null : uiController.get(holders);
        if (ui == null || Boolean.TRUE.equals(inOverview.invoke(ui))
                || animator.get(controller) instanceof Animator running && running.isStarted()) return;

        createStash.invoke(controller, true, 0L, 0, false, "Finish interrupted app stash");
        if (animator.get(controller) instanceof AnimatorSet settle) {
            settle.start();
            settle.end();
        }
    }
}
