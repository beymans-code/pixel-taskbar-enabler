package dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.mods;

import android.content.Context;

import dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.TaskbarActivator;
import dev.beyman.pixeltaskbarenabler.xposed.modpacks.launcher.TaskbarSettings;
import dev.beyman.pixeltaskbarenabler.xposed.utils.reflection.ReflectedClass;

import static de.robv.android.xposed.XposedHelpers.getObjectField;

/**
 * Submódulo encargado de inyectar y forzar la habilitación de la Barra de Tareas (Taskbar).
 * Contiene los hooks que modifican las propiedades del dispositivo (ej. hacerse pasar por Tablet 
 * o Pantalla Grande) y aplica soluciones (workarounds) para visibilidad en la pantalla de inicio.
 */
public class TaskbarMod extends BaseLauncherMod {

    private static final int CENTER_LISTENER_TAG = 0x7f5e0010;

    public TaskbarMod(TaskbarActivator activator, Context context, TaskbarSettings settings) {
        super(activator, context, settings);
    }

    /**
     * Aplica los hooks necesarios para forzar la inicialización y despliegue del Taskbar.
     */
    private boolean isTransientTaskbar(Object context) {
        if (context == null) return false;
        try {
            return de.robv.android.xposed.XposedHelpers.getBooleanField(context, "mIsTransient");
        } catch (Throwable t) {
            return false;
        }
    }


    @Override
    public void applyHooks() throws Throwable {
        ReflectedClass FlagsClass = ReflectedClass.ofIfPossible("com.android.launcher3.Flags");
        ReflectedClass DisplayControllerInfoClass = ReflectedClass.ofIfPossible("com.android.launcher3.display.LauncherDisplayInfo");
        ReflectedClass TaskbarConfigurationClass = ReflectedClass.ofIfPossible("com.android.launcher3.deviceprofile.TaskbarConfiguration");
        ReflectedClass DevicePropertiesClass = ReflectedClass.ofIfPossible("com.android.launcher3.deviceprofile.DeviceProperties");
        ReflectedClass TaskbarOverlayDragLayerClass = ReflectedClass.ofIfPossible("com.android.launcher3.taskbar.overlay.TaskbarOverlayDragLayer");
        ReflectedClass KeyboardQuickSwitchControllerClass = ReflectedClass.ofIfPossible("com.android.launcher3.taskbar.KeyboardQuickSwitchController");
        ReflectedClass StateControllerClass = ReflectedClass.ofIfPossible("com.android.launcher3.taskbar.TaskbarLauncherStateController");
        ReflectedClass QuickSwitchStateClass = ReflectedClass.ofIfPossible("com.android.launcher3.uioverrides.states.QuickSwitchState");
        ReflectedClass TaskbarUiControllerClass = ReflectedClass.ofIfPossible("com.android.launcher3.taskbar.FallbackTaskbarUIController");
        ReflectedClass TaskbarDragLayerClass = ReflectedClass.ofIfPossible("com.android.launcher3.taskbar.TaskbarDragLayer");
        ReflectedClass BaseDragLayerClass = ReflectedClass.ofIfPossible("com.android.launcher3.views.BaseDragLayer");
        ReflectedClass TaskbarStashControllerClass = ReflectedClass.ofIfPossible("com.android.launcher3.taskbar.TaskbarStashController");

        // Activa la *flag* nativa de Android 15 para forzar la barra de tareas en teléfonos.
        if (FlagsClass != null) {
            FlagsClass.before("enableTaskbarOnPhones").run(param -> {
                if (mSettings.taskbarMode == TaskbarSettings.TASKBAR_ON) param.setResult(true);
            });
        }

        // Modifica la información del controlador de pantalla (DisplayController)
        // para decirle al sistema operativo que este dispositivo es una tablet.
        if (DisplayControllerInfoClass != null) {
            DisplayControllerInfoClass
                    .before("isTablet")
                    .run(param -> {
                        if (mSettings.taskbarMode != TaskbarSettings.TASKBAR_ON) return;
                        param.setResult(mSettings.taskbarMode == TaskbarSettings.TASKBAR_ON);
                    });
        }

        // Activa la bandera interna "isTaskbarPresent" dentro de la configuración
        // específica del Taskbar en el perfil del dispositivo (DeviceProfile).
        if (TaskbarConfigurationClass != null) {
            TaskbarConfigurationClass
                    .afterConstruction()
                    .run(param -> {
                        if (mSettings.taskbarMode == TaskbarSettings.TASKBAR_ON) {
                            try {
                                de.robv.android.xposed.XposedHelpers.setBooleanField(param.thisObject, "isTaskbarPresent", true);
                            } catch (Throwable ignored) {
                            }
                        }
                    });
        }
        // Hook para escalar visualmente toda la capa contenedora del Taskbar a través del Canvas
        // Esto evita el doble escalado que ocurría al usar View.setScaleX/Y (que recortaba los bordes)
        if (TaskbarDragLayerClass != null) {
            TaskbarDragLayerClass
                    .before("dispatchDraw")
                    .run(param -> {
                        if (mSettings.taskbarMode != TaskbarSettings.TASKBAR_ON) return;
                        
                        android.view.View view = (android.view.View) param.thisObject;
                        if (!isTransientTaskbar(view.getContext())) return;
                        
                        float scale = mSettings.taskbarScale;
                        if (scale != 1.0f) {
                            android.graphics.Canvas canvas = (android.graphics.Canvas) param.args[0];
                            canvas.save();
                            canvas.scale(scale, scale, view.getWidth() / 2f, view.getHeight());
                        }
                    });

            TaskbarDragLayerClass
                    .after("dispatchDraw")
                    .run(param -> {
                        if (mSettings.taskbarMode != TaskbarSettings.TASKBAR_ON) return;
                        
                        android.view.View view = (android.view.View) param.thisObject;
                        if (!isTransientTaskbar(view.getContext())) return;
                        
                        float scale = mSettings.taskbarScale;
                        if (scale != 1.0f) {
                            android.graphics.Canvas canvas = (android.graphics.Canvas) param.args[0];
                            canvas.restore();
                        }
                    });
        }

        // Como escalamos la vista, los toques físicos ya no coinciden con la ubicación visual.
        // Aplicamos la matriz inversa a los eventos táctiles para que coincidan.
        if (BaseDragLayerClass != null) {
            BaseDragLayerClass
                    .before("dispatchTouchEvent")
                    .run(param -> {
                        if (mSettings.taskbarMode != TaskbarSettings.TASKBAR_ON) return;
                        
                        android.view.View view = (android.view.View) param.thisObject;
                        if (!isTransientTaskbar(view.getContext())) return;
                        
                        float scale = mSettings.taskbarScale;
                        if (scale != 1.0f) {
                            // Solo interceptar para la barra de tareas
                            if (view.getClass().getName().contains("TaskbarDragLayer")) {
                                android.view.MotionEvent event = (android.view.MotionEvent) param.args[0];
                                android.graphics.Matrix m = new android.graphics.Matrix();
                                // La matriz de toque debe ser el inverso de la matriz de escalado visual
                                m.setScale(1f / scale, 1f / scale, view.getWidth() / 2f, view.getHeight());
                                event.transform(m);
                            }
                        }
                    });
        }

        // Al achicar visualmente el Taskbar, debemos avisarle al sistema Android 
        // para que reduzca el inset y las aplicaciones puedan bajar a usar ese espacio extra.
        if (TaskbarStashControllerClass != null) {
            InterruptedTaskbarStash.install(mContext, mSettings, TaskbarStashControllerClass.getClazz());
            TaskbarStashControllerClass
                    .after("getContentHeightToReportToApps")
                    .run(param -> {
                        if (mSettings.taskbarMode != TaskbarSettings.TASKBAR_ON) return;
                        
                        Object activity = de.robv.android.xposed.XposedHelpers.getObjectField(param.thisObject, "mActivity");
                        if (!isTransientTaskbar(activity)) return;
                        
                        float scale = mSettings.taskbarScale;
                        if (scale != 1.0f) {
                            int result = (int) param.getResult();
                            param.setResult(Math.round(result * scale));
                        }
                    });
        }

        // Intercepta las propiedades del dispositivo recién creado (DeviceProperties) 
        // para forzar las banderas: isPhone=false, isTablet=true, isLargeScreen=true y isTaskbarPresent=true.
        if (DevicePropertiesClass != null) {
            DevicePropertiesClass
                    .afterConstruction()
                    .run(param -> {
                        if (mSettings.taskbarMode == TaskbarSettings.TASKBAR_ON) {
                            try {
                                de.robv.android.xposed.XposedHelpers.setBooleanField(param.thisObject, "isPhone", false);
                            } catch (Throwable ignored) {
                            }
                            try {
                                de.robv.android.xposed.XposedHelpers.setBooleanField(param.thisObject, "isTablet", true);
                            } catch (Throwable ignored) {
                            } // For Android 15 and below
                            try {
                                de.robv.android.xposed.XposedHelpers.setBooleanField(param.thisObject, "isLargeScreen", true);
                            } catch (Throwable ignored) {
                            } // For Android 17+
                            try {
                                de.robv.android.xposed.XposedHelpers.setBooleanField(param.thisObject, "isTaskbarPresent", true);
                            } catch (Throwable ignored) {
                            }
                        }
                    });
        }


        // Put All-Apps and its divider on the right by reusing Pixel Launcher's native RTL path:
        // it already orders the children, handles offsets/borders and flips the pinning translation.
        ReflectedClass TaskbarViewClass = ReflectedClass.ofIfPossible("com.android.launcher3.taskbar.TaskbarView");
        TaskbarViewClass.after("updateItemsTraced").run(param -> {
            if (!isAllAppsOnRight()) return;
            try {
                mirrorTaskbar((android.view.ViewGroup) param.thisObject);
            } catch (Throwable t) {
                android.util.Log.e("PTE-Taskbar", "mirrorTaskbar failed", t);
            }
        });

        // The controller only needs the RTL flag while it computes the All-Apps pinning translation.
        ReflectedClass TaskbarViewControllerClass = ReflectedClass.ofIfPossible("com.android.launcher3.taskbar.TaskbarViewController");
        String pinning = "updateTaskbarIconTranslationXForPinning";
        TaskbarViewControllerClass.before(pinning).run(param -> setControllerRtl(param.thisObject, true));
        TaskbarViewControllerClass.after(pinning).run(param -> setControllerRtl(param.thisObject, false));
    }

    /**
     * TaskbarView lays its children out from the last one to the first one (right to left), so the
     * mirrored order puts All-Apps and its divider on the right. An RTL layout direction on the bar
     * makes onLayout apply its All-Apps offset on the matching side, while the icon containers keep
     * their own LTR direction so their icons are not reversed.
     */
    private void mirrorTaskbar(android.view.ViewGroup bar) {
        String[] fields = {"mRecentsAppIconContainer", "mTaskbarRecentsDividerContainer",
                "mHotseatIconsContainer", "mTaskbarDividerContainer", "mAllAppsButtonContainer"};
        bar.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        int target = bar.getChildCount();
        for (int i = fields.length - 1; i >= 0; i--) {
            Object field = getObjectField(bar, fields[i]);
            if (!(field instanceof android.view.View) || ((android.view.View) field).getParent() != bar) continue;
            android.view.View view = (android.view.View) field;
            if (view instanceof android.view.ViewGroup && !fields[i].contains("Divider") && !fields[i].contains("AllApps")) {
                view.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
            }
            target--;
            if (bar.getChildAt(target) != view) {
                bar.removeView(view);
                bar.addView(view, target);
            }
        }
        // Center the All-Apps button once the bar finishes each layout pass
        if (bar.getTag(CENTER_LISTENER_TAG) == null) {
            bar.setTag(CENTER_LISTENER_TAG, Boolean.TRUE);
            bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (isAllAppsOnRight()) centerAllApps(bar);
            });
        }
    }

    private void centerAllApps(android.view.ViewGroup bar) {
        android.view.View allApps = (android.view.View) getObjectField(bar, "mAllAppsButtonContainer");
        android.graphics.Rect bounds = (android.graphics.Rect) getObjectField(bar, "mIconLayoutBounds");
        if (allApps == null || bounds == null) return;
        // Center All-Apps between the immediately preceding visible view (divider or icon container) and the right edge.
        android.view.View anchor = null;
        for (int i = bar.indexOfChild(allApps) - 1; i >= 0; i--) {
            android.view.View child = bar.getChildAt(i);
            if (child.getVisibility() == android.view.View.VISIBLE && child.getWidth() > 0) {
                anchor = child;
                break;
            }
        }
        if (anchor == null) return;
        boolean isDivider = anchor.getClass().getSimpleName().contains("Divider");
        float density = bar.getResources().getDisplayMetrics().density;
        float leftBoundary = isDivider
                ? visualCenterX(anchor)
                : anchor.getRight() - anchor.getPaddingRight() - density * 4f;
        float target = (leftBoundary + bounds.right) / 2f - density * 2.5f;
        float current = visualCenterX(allApps) + allApps.getTranslationX();
        allApps.offsetLeftAndRight(Math.round(target - current));
    }

    /** Center of the drawn icon, which sits inside the view's padding box. */
    private float visualCenterX(android.view.View view) {
        return (view.getLeft() + view.getRight() + view.getPaddingLeft() - view.getPaddingRight()) / 2f;
    }

    private boolean isAllAppsOnRight() {
        return mSettings.taskbarMode == TaskbarSettings.TASKBAR_ON && !mSettings.taskbarAllAppsLeft;
    }

    private void setControllerRtl(Object controller, boolean rtl) {
        if (isAllAppsOnRight()) {
            de.robv.android.xposed.XposedHelpers.setBooleanField(controller, "mIsRtl", rtl);
        }
    }
}
