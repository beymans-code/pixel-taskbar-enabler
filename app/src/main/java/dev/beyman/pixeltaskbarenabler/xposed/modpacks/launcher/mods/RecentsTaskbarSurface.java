package dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.mods;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Looper;
import android.view.Display;

import dev.beyman.pixeltaskbarenabler.Constants;
import dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.TaskbarSettings;
import dev.beyman.pixeltaskbarenabler.xposed.utils.reflection.ReflectedClass;
import dev.beyman.pixeltaskbarenabler.xposed.utils.toolkit.Logger;

import static de.robv.android.xposed.XposedHelpers.findField;
import static de.robv.android.xposed.XposedHelpers.findMethodExact;

final class RecentsTaskbarSurface {
    private RecentsTaskbarSurface() {}

    static void install(Context context, TaskbarSettings settings) {
        if (Build.VERSION.SDK_INT != 37) return;
        try {
            if (context.getPackageManager().getPackageInfo(Constants.LAUNCHER_PACKAGE, 0)
                    .getLongVersionCode() != 907) return;
            var handler = ReflectedClass.ofIfPossible("com.android.quickstep.AbsSwipeUpHandler").getClazz();
            if (handler == null) return;
            ClassLoader loader = handler.getClassLoader();
            var controller = Class.forName("com.android.quickstep.RecentsAnimationController", false, loader);
            var targets = Class.forName("com.android.quickstep.RecentsAnimationTargets", false, loader);
            var transition = Class.forName("android.window.TransitionInfo", false, loader);
            var start = findMethodExact(handler, "onRecentsAnimationStart", controller, targets, transition);
            var detach = findMethodExact(controller, "detachNavigationBarFromApp", boolean.class);
            var container = findField(handler, "mContainerInterface");
            var getInteractor = findMethodExact(container.getType(), "getTaskbarInteractor");
            var interactorUi = findField(getInteractor.getReturnType(), "taskbarUIController");
            var controllers = findField(interactorUi.getType(), "mControllers");
            var taskbarContext = findField(controllers.getType(), "taskbarActivityContext");
            var transientTaskbar = findField(taskbarContext.getType(), "mIsTransient");

            ReflectedClass.of(handler).after(start).run(param -> {
                if (settings.taskbarMode != TaskbarSettings.TASKBAR_ON
                        || Looper.myLooper() != Looper.getMainLooper()) return;
                try {
                    Object owner = container.get(param.thisObject);
                    Object interactor = owner == null ? null : getInteractor.invoke(owner);
                    Object ui = interactor == null ? null : interactorUi.get(interactor);
                    Object holder = ui == null ? null : controllers.get(ui);
                    if (holder == null || !(taskbarContext.get(holder) instanceof Context activity)
                            || !transientTaskbar.getBoolean(activity)) return;
                    Configuration config = activity.getResources().getConfiguration();
                    Display display = activity.getDisplay();
                    if (display == null || display.getDisplayId() != Display.DEFAULT_DISPLAY
                            || config.orientation != Configuration.ORIENTATION_PORTRAIT
                            || config.smallestScreenWidthDp <= 0 || config.smallestScreenWidthDp >= 600) return;

                    // Let the native taskbar transition independently of the moving app surface.
                    detach.invoke(param.args[0], false);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                    Logger.log("Could not detach the taskbar during the recents gesture", unavailable);
                }
            });
        } catch (ReflectiveOperationException | PackageManager.NameNotFoundException
                 | RuntimeException | LinkageError unavailable) {
            Logger.log("Recents taskbar surface hook unavailable", unavailable);
        }
    }
}
