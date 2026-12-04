package dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.mods;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import dev.beyman.pixeltaskbarenabler.Constants;
import dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.TaskbarSettings;
import dev.beyman.pixeltaskbarenabler.xposed.utils.reflection.ReflectedClass;
import dev.beyman.pixeltaskbarenabler.xposed.utils.toolkit.Logger;
import io.github.libxposed.api.XposedInterface;

import static de.robv.android.xposed.XposedHelpers.findField;
import static de.robv.android.xposed.XposedHelpers.findMethodExact;

/** Aligns only folder previews before Launcher hands off from the taskbar to the Home Dock. */
final class DockFolderAlignment {
    private static final String LAUNCHER = "com.android.launcher3.";
    private final TaskbarSettings settings;
    private final Class<?> folderIcon, itemInfo;
    private final Method getPreviewBounds, getIconViews, alignmentChanged;
    private final Field alignment, fraction, controllers, taskbarContext, dragLayer, transientTaskbar;
    private final Field viewController, taskbarView, launcher, activity, hotseat, hotseatItems, itemId;
    private final Map<Object, Map<View, Transform>> corrections = new WeakHashMap<>();
    private final Matrix matrix = new Matrix(), inverse = new Matrix();
    private final Rect preview = new Rect();
    private final RectF source = new RectF(), target = new RectF();
    private final float[] point = new float[2];
    private final int[] location = new int[2];

    static void install(Context context, TaskbarSettings settings) {
        if (Build.VERSION.SDK_INT != 37) return;
        try {
            if (context.getPackageManager().getPackageInfo(Constants.LAUNCHER_PACKAGE, 0)
                    .getLongVersionCode() != 907) return;
            var state = ReflectedClass.ofIfPossible(LAUNCHER + "taskbar.TaskbarLauncherStateController").getClazz();
            if (state != null) new DockFolderAlignment(settings, state).installHooks(state);
        } catch (ReflectiveOperationException | PackageManager.NameNotFoundException
                 | RuntimeException | LinkageError unavailable) {
            Logger.log("Dock folder alignment unavailable", unavailable);
        }
    }

    private DockFolderAlignment(TaskbarSettings settings, Class<?> state) throws ReflectiveOperationException {
        this.settings = settings;
        ClassLoader loader = state.getClassLoader();
        folderIcon = Class.forName(LAUNCHER + "folder.FolderIcon", false, loader);
        itemInfo = Class.forName(LAUNCHER + "model.data.ItemInfo", false, loader);
        itemId = findField(itemInfo, "id");
        getPreviewBounds = folderIcon.getMethod("getPreviewBounds", Rect.class);
        alignmentChanged = findMethodExact(state, "onIconAlignmentRatioChanged");
        alignment = findField(state, "mIconAlignment");
        fraction = findField(alignment.getType(), "value");
        controllers = findField(state, "mControllers");
        taskbarContext = findField(controllers.getType(), "taskbarActivityContext");
        dragLayer = findField(taskbarContext.getType(), "mDragLayer");
        transientTaskbar = findField(taskbarContext.getType(), "mIsTransient");
        viewController = findField(controllers.getType(), "taskbarViewController");
        taskbarView = findField(viewController.getType(), "mTaskbarView");
        getIconViews = taskbarView.getType().getMethod("getIconViews");
        launcher = findField(state, "mLauncher");
        activity = findField(launcher.getType(), "launcher");
        hotseat = findField(activity.getType(), "mHotseat");
        hotseatItems = findField(hotseat.getType(), "mShortcutsAndWidgets");
    }

    private void installHooks(Class<?> state) {
        ReflectedClass host = ReflectedClass.of(state);
        Set<XposedInterface.HookHandle> before = host.before(alignmentChanged).run(param -> {
            Map<View, Transform> previous = corrections.remove(param.thisObject);
            if (previous != null) previous.forEach((view, original) -> original.restore(view));
        });
        try {
            host.after(alignmentChanged).run(param -> {
                if (settings.taskbarMode != TaskbarSettings.TASKBAR_ON) return;
                try {
                    alignFolders(param.thisObject);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                    Logger.log("Could not align the Dock folder preview", unavailable);
                }
            });
        } catch (RuntimeException | LinkageError unavailable) {
            before.forEach(XposedInterface.HookHandle::unhook);
            throw unavailable;
        }
    }

    private void alignFolders(Object state) throws ReflectiveOperationException {
        float progress = Math.max(0f, Math.min(1f, (fraction.getFloat(alignment.get(state)) - .32f) / .61f));
        if (progress == 0f) return;
        progress *= progress * (3f - 2f * progress);
        Object holders = controllers.get(state);
        Object owner = holders == null ? null : taskbarContext.get(holders);
        if (!(owner instanceof Context context) || !transientTaskbar.getBoolean(owner)) return;
        Configuration config = context.getResources().getConfiguration();
        Display display = context.getDisplay();
        if (display == null || display.getDisplayId() != Display.DEFAULT_DISPLAY
                || config.orientation != Configuration.ORIENTATION_PORTRAIT
                || config.smallestScreenWidthDp <= 0 || config.smallestScreenWidthDp >= 600) return;

        Object interactor = launcher.get(state);
        Object home = interactor == null ? null : activity.get(interactor);
        Object dock = home == null ? null : hotseat.get(home);
        if (dock == null || !(hotseatItems.get(dock) instanceof ViewGroup row) || !row.isAttachedToWindow()) return;
        Object controller = viewController.get(holders);
        Object taskbar = controller == null ? null : taskbarView.get(controller);
        if (taskbar == null || !(dragLayer.get(owner) instanceof View layer)) return;
        float scale = settings.taskbarScale;
        if (scale <= 0f || !Float.isFinite(scale)) return;
        layer.getLocationOnScreen(location);
        float pivotX = location[0] + layer.getWidth() / 2f;
        float pivotY = location[1] + layer.getHeight();

        for (View icon : (View[]) getIconViews.invoke(taskbar)) {
            if (!folderIcon.isInstance(icon) || !(icon.getParent() instanceof View parent)) continue;
            View match = findFolder(row, icon.getTag());
            if (match == null || !boundsOnScreen(icon, source) || !boundsOnScreen(match, target)) continue;
            // TaskbarMod scales the drag layer on its Canvas, which view matrices cannot see.
            target.set(pivotX + (target.left - pivotX) / scale, pivotY + (target.top - pivotY) / scale,
                    pivotX + (target.right - pivotX) / scale, pivotY + (target.bottom - pivotY) / scale);
            matrix.reset();
            parent.transformMatrixToGlobal(matrix);
            if (!matrix.invert(inverse)) continue;
            float x = lerp(source.centerX(), target.centerX(), progress);
            float y = lerp(source.centerY(), target.centerY(), progress);
            Transform correction = new Transform(icon);
            try {
                icon.setScaleX(correction.sx * lerp(1f, target.width() / source.width(), progress));
                icon.setScaleY(correction.sy * lerp(1f, target.height() / source.height(), progress));
                if (boundsOnScreen(icon, source)) {
                    point[0] = x - source.centerX();
                    point[1] = y - source.centerY();
                    inverse.mapVectors(point);
                    icon.setTranslationX(correction.x + point[0]);
                    icon.setTranslationY(correction.y + point[1]);
                }
            } finally {
                correction.captureApplied(icon);
                corrections.computeIfAbsent(state, ignored -> new WeakHashMap<>()).put(icon, correction);
            }
        }
    }

    private View findFolder(ViewGroup row, Object tag) throws IllegalAccessException {
        if (!itemInfo.isInstance(tag)) return null;
        int id = itemId.getInt(tag);
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            Object candidate = child.getTag();
            if (folderIcon.isInstance(child) && (tag == candidate
                    || id >= 0 && itemInfo.isInstance(candidate) && itemId.getInt(candidate) == id)) return child;
        }
        return null;
    }

    private boolean boundsOnScreen(View view, RectF out) throws ReflectiveOperationException {
        if (!view.isAttachedToWindow() || !view.isLaidOut()) return false;
        preview.setEmpty();
        getPreviewBounds.invoke(view, preview);
        if (preview.isEmpty()) return false;
        out.set(preview);
        matrix.reset();
        view.transformMatrixToGlobal(matrix);
        matrix.mapRect(out);
        View root = view.getRootView();
        matrix.reset();
        root.transformMatrixToGlobal(matrix);
        point[0] = point[1] = 0f;
        matrix.mapPoints(point);
        root.getLocationOnScreen(location);
        out.offset(location[0] - point[0], location[1] - point[1]);
        return !out.isEmpty();
    }

    private static float lerp(float from, float to, float fraction) {
        return from + (to - from) * fraction;
    }

    private static final class Transform {
        final float x, y, sx, sy;
        float appliedX, appliedY, appliedSx, appliedSy;

        Transform(View view) {
            x = view.getTranslationX();
            y = view.getTranslationY();
            sx = view.getScaleX();
            sy = view.getScaleY();
        }

        void captureApplied(View view) {
            appliedX = view.getTranslationX();
            appliedY = view.getTranslationY();
            appliedSx = view.getScaleX();
            appliedSy = view.getScaleY();
        }

        void restore(View view) {
            if (view.getTranslationX() == appliedX) view.setTranslationX(x);
            if (view.getTranslationY() == appliedY) view.setTranslationY(y);
            if (view.getScaleX() == appliedSx) view.setScaleX(sx);
            if (view.getScaleY() == appliedSy) view.setScaleY(sy);
        }
    }
}
