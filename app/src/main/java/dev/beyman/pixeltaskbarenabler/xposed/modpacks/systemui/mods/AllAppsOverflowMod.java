package dev.beyman.pixeltaskbarenabler.xposed.modpacks.systemui.mods;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.TypedArray;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Process;
import android.os.UserHandle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import dev.beyman.pixeltaskbarenabler.xposed.utils.reflection.ReflectedClass;
import dev.beyman.pixeltaskbarenabler.xposed.utils.toolkit.Logger;

/**
 * Replaces the content of the bubble overflow window ("recent bubbles") with a grid of every
 * launchable app. Tapping an app opens it as an app bubble.
 */
public class AllAppsOverflowMod {
    private static final String TAG = "PTE-AllApps";
    /** Larger than any field height: the drawable clamps it, giving a pill shape. */
    private static final float SEARCH_FIELD_RADIUS = 1000f;
    private static final String GRID_TAG = "pte_all_apps_grid";
    private static final String CONTAINER_CLASS = "com.android.wm.shell.bubbles.BubbleOverflowContainerView";

    private static final class AppEntry {
        final String label;
        final Drawable icon;
        final Intent intent;

        AppEntry(String label, Drawable icon, Intent intent) {
            this.label = label;
            this.icon = icon;
            this.intent = intent;
        }
    }

    private static void log(String message) {
        Log.i(TAG, message);
        Logger.log(message);
    }

    private static void logE(String message, Throwable t) {
        Log.e(TAG, message, t);
        Logger.log(message, t);
    }

    /** Refreshes the all apps window theme from BubbleController (theme or uiMode change). */
    private static void refreshFromController(Object controller) {
        try {
            Object bubbleData = XposedHelpers.getObjectField(controller, "mBubbleData");
            Object overflow = XposedHelpers.getObjectField(bubbleData, "mOverflow");
            Object expandedView = overflow == null ? null : XposedHelpers.getObjectField(overflow, "expandedView");
            Object container = expandedView == null ? null : XposedHelpers.getObjectField(expandedView, "mOverflowView");
            if (container instanceof View) scheduleThemeRefresh((View) container);
        } catch (Throwable t) {
            logE("AllAppsOverflowMod: failed to refresh the theme from the controller", t);
        }
    }

    public void applyHooks() {
        ReflectedClass controllerClass = ReflectedClass.ofIfPossible("com.android.wm.shell.bubbles.BubbleController");
        controllerClass.after("onConfigurationChanged").run(param -> refreshFromController(param.thisObject));
        controllerClass.after("onThemeChanged").run(param -> refreshFromController(param.thisObject));

        ReflectedClass.ofIfPossible("com.android.wm.shell.bubbles.BubbleExpandedView").after("applyThemeAttrs").run(param -> {
            try {
                if (!XposedHelpers.getBooleanField(param.thisObject, "mIsOverflow")) return;
                Object overflowView = XposedHelpers.getObjectField(param.thisObject, "mOverflowView");
                if (overflowView instanceof View && ((View) overflowView).findViewWithTag(GRID_TAG) != null) {
                    applyPanelBackground((View) overflowView);
                }
            } catch (Throwable t) {
                logE("AllAppsOverflowMod: failed to keep the panel background", t);
            }
        });

        ReflectedClass containerClass = ReflectedClass.ofIfPossible(CONTAINER_CLASS);
        if (containerClass.getClazz() == null) {
            logE("AllAppsOverflowMod: " + CONTAINER_CLASS + " not found", null);
            return;
        }

        try {
            XposedHelpers.findAndHookMethod(containerClass.getClazz(), "show", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    // The original show() calls requestFocus() on the container, which steals the
                    // focus from the search field every time the layout changes (e.g. IME shown).
                    View root = ((View) param.thisObject).findViewWithTag(GRID_TAG);
                    if (root instanceof ViewGroup) {
                        View search = root instanceof ViewGroup ? searchOf((ViewGroup) root) : null;
                        if (search != null && search.hasFocus()) {
                            param.setResult(null);
                        }
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        showAllApps((LinearLayout) param.thisObject);
                    } catch (Throwable t) {
                        logE("AllAppsOverflowMod: failed to show all apps", t);
                    }
                }
            });

            // The panel background changes live on light / dark switches: follow it
            XposedHelpers.findAndHookMethod(containerClass.getClazz(), "updateTheme", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        scheduleThemeRefresh((View) param.thisObject);
                    } catch (Throwable t) {
                        logE("AllAppsOverflowMod: failed to update the search field theme", t);
                    }
                }
            });

            // Keep the original empty state / recycler hidden whenever the overflow refreshes
            XposedHelpers.findAndHookMethod(containerClass.getClazz(), "updateEmptyStateVisibility", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        View grid = ((View) param.thisObject).findViewWithTag(GRID_TAG);
                        if (grid != null) {
                            hideOriginalContent(param.thisObject);
                            // Called after the overflow bubbles change: refresh the recent section
                            refreshRecents(param.thisObject);
                        }
                    } catch (Throwable t) {
                        logE("AllAppsOverflowMod: failed to hide original content", t);
                    }
                }
            });
            log("AllAppsOverflowMod successfully applied.");
        } catch (Throwable t) {
            logE("Error hooking BubbleOverflowContainerView", t);
        }
    }

    private static void hideOriginalContent(Object container) {
        View recycler = (View) XposedHelpers.getObjectField(container, "mRecyclerView");
        View emptyState = (View) XposedHelpers.getObjectField(container, "mEmptyState");
        if (recycler != null) recycler.setVisibility(View.GONE);
        if (emptyState != null) emptyState.setVisibility(View.GONE);
    }

    private void showAllApps(final LinearLayout container) {
        View recycler = (View) XposedHelpers.getObjectField(container, "mRecyclerView");
        if (recycler == null || !(recycler.getParent() instanceof ViewGroup)) return;

        ViewGroup parent = (ViewGroup) recycler.getParent();
        Context context = container.getContext();

        LinearLayout root = (LinearLayout) container.findViewWithTag(GRID_TAG);
        if (root == null) {
            root = new LinearLayout(context);
            root.setTag(GRID_TAG);
            root.setOrientation(LinearLayout.VERTICAL);
            int pad = dp(context, 8);

            EditText search = new EditText(context);
            search.setSingleLine(true);
            search.setHint(searchHint(context));
            search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            search.setInputType(InputType.TYPE_CLASS_TEXT);
            search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            search.setTypeface(bodyTypeface(context));
            int initFg = resolveTextColor(context);
            search.setTextColor(initFg);
            search.setHintTextColor(onSurfaceVariant(context));
            int textColor = initFg;
            // Opaque base (panel color, set once attached) under the pill, so the grid scrolling
            // behind the field never shows through it. Colors are Material 3 roles, see applySearchColors()
            GradientDrawable base = new GradientDrawable();
            base.setShape(GradientDrawable.RECTANGLE);
            // Final margins and radius from the start, so the field doesn't jump after the first layout
            int fieldGap = BubbleInsets.contentInset(context);
            int fieldSide = Math.max(0, fieldGap - parent.getPaddingLeft());
            // Fully rounded ends (GradientDrawable clamps the radius to half the field height)
            float fieldRadius = SEARCH_FIELD_RADIUS;
            base.setCornerRadius(fieldRadius);
            base.setColor(0);
            GradientDrawable pill = new GradientDrawable();
            pill.setShape(GradientDrawable.RECTANGLE);
            pill.setCornerRadius(fieldRadius);
            pill.setColor((textColor & 0x00FFFFFF) | 0x24000000);
            search.setBackground(new LayerDrawable(new Drawable[]{base, pill}));
            // Drawn above the grid (which slides under it), without casting a shadow
            search.setTranslationZ(1f);
            search.setOutlineProvider(null);
            search.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
            Drawable searchIcon = SearchIconDrawable.create(context);
            if (searchIcon == null) {
                searchIcon = context.getDrawable(android.R.drawable.ic_menu_search);
                if (searchIcon != null) searchIcon = searchIcon.mutate();
            }
            if (searchIcon != null) {
                search.setCompoundDrawablesWithIntrinsicBounds(searchIcon, null, null, null);
                search.setCompoundDrawablePadding(dp(context, 12));
            }
            search.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    ((EditText) v).setText("");
                }
            });
            // The field sits at the bottom, within thumb reach, with the same gap at the bottom and sides
            LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            searchParams.setMargins(fieldSide, 0, fieldSide, fieldGap);

            GridView newGrid = new GridView(context);
            newGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
            newGrid.setVerticalScrollBarEnabled(false);
            newGrid.setClipToPadding(false);
            // No square list selector: each app cell has its own rounded ripple
            newGrid.setSelector(new ColorDrawable(0));
            newGrid.setDrawSelectorOnTop(false);
            newGrid.setClipChildren(false); // the divider draws over the empty cells of its row
            newGrid.setPadding(pad, pad, pad, pad);
            android.widget.FrameLayout gridSlot = new android.widget.FrameLayout(context);
            gridSlot.addView(newGrid, new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            android.widget.ProgressBar loader = new android.widget.ProgressBar(context);
            loader.setTag(LOADER_TAG);
            loader.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(resolveTextColor(context)));
            android.widget.FrameLayout.LayoutParams loaderLp = new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            loaderLp.gravity = Gravity.CENTER;
            gridSlot.addView(loader, loaderLp);

            root.addView(gridSlot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            root.addView(search, searchParams);

            // The grid ends at the vertical middle of the field, where the pill spans its full
            // width, so scrolled icons are cut behind the field instead of beside its rounded ends.
            // The overlap is the field's negative top margin (a negative margin on the weighted
            // grid would be ignored by LinearLayout when measuring).
            search.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                try {
                    int overlap = (b - t) / 2;
                    // Same visible gap at the bottom and at the sides; the side gap already
                    // includes the overflow container's horizontal padding
                    int gap = BubbleInsets.contentInset(v.getContext());
                    int sideMargin = Math.max(0, gap - containerPadding(v));
                    LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) v.getLayoutParams();
                    if (params.topMargin != -overlap || params.bottomMargin != gap
                            || params.leftMargin != sideMargin || params.rightMargin != sideMargin) {
                        params.topMargin = -overlap;
                        params.bottomMargin = gap;
                        params.leftMargin = sideMargin;
                        params.rightMargin = sideMargin;
                        newGrid.setPadding(pad, pad, pad, pad + overlap);
                        v.setLayoutParams(params);
                    }
                    updateSearchBackground(v);
                } catch (Throwable t2) {
                    logE("AllAppsOverflowMod: failed to place the grid under the search field", t2);
                }
            });

            parent.addView(root, parent.indexOfChild(recycler) + 1, layoutParamsFor(parent));
        }
        final EditText searchView = searchOf(root);
        final GridView gridView = gridOf(root);

        int columnWidth = dp(context, 88);
        int width = container.getWidth() > 0 ? container.getWidth() : context.getResources().getDisplayMetrics().widthPixels;
        gridView.setNumColumns(Math.max(3, width / columnWidth));

        hideOriginalContent(container);
        refreshTheme(container, false);
        root.setVisibility(View.VISIBLE);

        final Object expandedViewManager = XposedHelpers.getObjectField(container, "mExpandedViewManager");
        final View loaderView = root.findViewWithTag(LOADER_TAG);
        if (gridView.getAdapter() != null) {
            if (loaderView != null) loaderView.setVisibility(View.GONE);
            refreshRecents(container); // Already populated; keep the current query and focus
            return;
        }
        if (loaderView != null) {
            loaderView.setVisibility(View.VISIBLE);
            if (loaderView instanceof android.widget.ProgressBar) {
                ((android.widget.ProgressBar) loaderView).setIndeterminateTintList(
                        android.content.res.ColorStateList.valueOf(resolveTextColor(context)));
            }
        }

        final Context appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;

        new Thread(() -> {
            final List<AppEntry> entries = loadApps(appContext);
            // The overflow view belongs to the WM Shell thread, so post through the view itself
            container.post(() -> {
                if (loaderView != null) loaderView.setVisibility(View.GONE);
                final AppsAdapter adapter = new AppsAdapter(gridView.getContext(), entries);
                gridView.setAdapter(adapter);
                refreshRecents(container);
                gridView.setOnItemClickListener((p, v, position, id) -> {
                    AppEntry entry = adapter.getEntry(position);
                    if (entry != null) launchAsBubble(gridView, appContext, expandedViewManager, entry.intent);
                });
                searchView.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        adapter.filter(s.toString());
                        // Results grow upwards from the field: the best match is closest to the thumb
                        gridView.setStackFromBottom(!s.toString().trim().isEmpty());
                    }

                    @Override
                    public void afterTextChanged(Editable s) {
                    }
                });
                searchView.setOnEditorActionListener((tv, actionId, event) -> {
                    AppEntry first = adapter.bestMatch();
                    if (first != null && actionId == EditorInfo.IME_ACTION_SEARCH) {
                        launchAsBubble(gridView, appContext, expandedViewManager, first.intent);
                        return true;
                    }
                    return false;
                });
            });
        }, "PTE-AllApps-Loader").start();
    }

    /**
     * Packages of the apps recently opened as bubbles, most recent first: the active bubbles and
     * the overflow ("recent bubbles") ones from BubbleData, ordered by Bubble.getLastActivity().
     * Only bubbles of this user are used, matching the apps list.
     */
    private static List<String> recentBubblePackages(Object expandedViewManager) {
        List<String> packages = new ArrayList<>();
        try {
            Object controller = XposedHelpers.getObjectField(expandedViewManager, "$controller");
            Object bubbleData = XposedHelpers.getObjectField(controller, "mBubbleData");
            List<Object> bubbles = new ArrayList<>();
            Object active = XposedHelpers.getObjectField(bubbleData, "mBubbles");
            if (active instanceof List) bubbles.addAll((List<?>) active);
            Object overflow = XposedHelpers.callMethod(bubbleData, "getOverflowBubbles");
            if (overflow instanceof List) bubbles.addAll((List<?>) overflow);

            List<long[]> order = new ArrayList<>();
            for (int i = 0; i < bubbles.size(); i++) {
                long last = 0;
                try {
                    last = (Long) XposedHelpers.callMethod(bubbles.get(i), "getLastActivity");
                } catch (Throwable ignored) {
                }
                order.add(new long[]{last, i});
            }
            Collections.sort(order, (a, b) -> Long.compare(b[0], a[0]));
            for (long[] item : order) {
                Object bubble = bubbles.get((int) item[1]);
                // The apps list only has this user's apps: skip other profiles (e.g. work) so a
                // work bubble isn't shown as the personal app of the same package
                Object user = XposedHelpers.getObjectField(bubble, "mUser");
                if (user != null && !Process.myUserHandle().equals(user)) continue;
                Object pkg = XposedHelpers.getObjectField(bubble, "mPackageName");
                if (pkg instanceof String && !packages.contains(pkg)) packages.add((String) pkg);
            }
        } catch (Throwable t) {
            logE("AllAppsOverflowMod: failed to read the recent bubbles", t);
        }
        return packages;
    }

    /** Updates the "recent" section of the grid from SystemUI's bubble data. */
    private static void refreshRecents(Object container) {
        try {
            View root = ((View) container).findViewWithTag(GRID_TAG);
            if (!(root instanceof ViewGroup)) return;
            GridView grid = gridOf((ViewGroup) root);
            if (grid == null || !(grid.getAdapter() instanceof AppsAdapter)) return;
            Object expandedViewManager = XposedHelpers.getObjectField(container, "mExpandedViewManager");
            ((AppsAdapter) grid.getAdapter()).setRecentPackages(
                    recentBubblePackages(expandedViewManager), grid.getNumColumns());
        } catch (Throwable t) {
            logE("AllAppsOverflowMod: failed to refresh the recent section", t);
        }
    }

    private static EditText searchOf(ViewGroup root) {
        for (int i = 0; i < root.getChildCount(); i++) {
            if (root.getChildAt(i) instanceof EditText) return (EditText) root.getChildAt(i);
        }
        return null;
    }

    private static GridView gridOf(ViewGroup root) {
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof GridView) return (GridView) child;
            if (child instanceof ViewGroup) {
                GridView nested = gridOf((ViewGroup) child);
                if (nested != null) return nested;
            }
        }
        return null;
    }

    private static ViewGroup.LayoutParams layoutParamsFor(ViewGroup parent) {
        if (parent instanceof LinearLayout) {
            return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        } else if (parent instanceof FrameLayout) {
            return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static Drawable renderIcon(Context context, Drawable raw, int sizePx) {
        if (raw == null) return null;
        try {
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                    sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(bmp);
            raw.setBounds(0, 0, sizePx, sizePx);
            raw.draw(canvas);
            return new android.graphics.drawable.BitmapDrawable(context.getResources(), bmp);
        } catch (Throwable t) {
            return raw;
        }
    }

    private static List<AppEntry> loadApps(Context context) {
        PackageManager pm = context.getPackageManager();
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(query, 0);
        List<AppEntry> entries = new ArrayList<>(resolved.size());
        int iconSize = dp(context, 48);
        for (ResolveInfo info : resolved) {
            try {
                Intent launch = new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setClassName(info.activityInfo.packageName, info.activityInfo.name)
                        .setPackage(info.activityInfo.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                Drawable icon = renderIcon(context, info.loadIcon(pm), iconSize);
                entries.add(new AppEntry(String.valueOf(info.loadLabel(pm)), icon, launch));
            } catch (Throwable t) {
                logE("AllAppsOverflowMod: skipping " + info.activityInfo, t);
            }
        }
        final Collator collator = Collator.getInstance();
        Collections.sort(entries, (a, b) -> collator.compare(a.label, b.label));
        return entries;
    }

    private static boolean isImeVisible(Object controller) {
        try {
            Object stackView = XposedHelpers.getObjectField(controller, "mStackView");
            Object positioner = stackView == null ? null : XposedHelpers.getObjectField(stackView, "mPositioner");
            return positioner != null && XposedHelpers.getBooleanField(positioner, "mImeVisible");
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Opens the app as a bubble. While the keyboard of the search field is open, BubblePositioner
     * sizes new bubbles for the keyboard height and only grows them once it is gone, which shows
     * as a late resize. So the keyboard is hidden first, and the bubble opens as soon as the
     * system reports it hidden (with a timeout), at its final size and position.
     */
    private static void launchAsBubble(View anchor, Context context, Object expandedViewManager, Intent intent) {
        Object controller;
        try {
            controller = XposedHelpers.getObjectField(expandedViewManager, "$controller");
        } catch (Throwable t) {
            openBubble(anchor, context, expandedViewManager, intent);
            return;
        }
        if (!isImeVisible(controller)) {
            openBubble(anchor, context, expandedViewManager, intent);
            return;
        }
        try {
            XposedHelpers.callMethod(controller, "hideCurrentInputMethod");
        } catch (Throwable t) {
            logE("AllAppsOverflowMod: failed to hide the keyboard", t);
        }
        if (ReverseBubbleLayoutMod.sApplied) {
            // The bottom layout owns the sizing: make it ignore the closing keyboard and open now
            ReverseBubbleLayoutMod.ignoreImeFor(1500);
            log("AllAppsOverflowMod: opening bubble ignoring the closing keyboard");
            openBubble(anchor, context, expandedViewManager, intent);
            return;
        }
        final long deadline = android.os.SystemClock.uptimeMillis() + 700;
        final Object finalController = controller;
        anchor.post(new Runnable() {
            @Override
            public void run() {
                if (isImeVisible(finalController) && android.os.SystemClock.uptimeMillis() < deadline) {
                    anchor.postDelayed(this, 16);
                    return;
                }
                // One more beat so the stack applies its own "keyboard hidden" layout first
                anchor.postDelayed(() -> openBubble(anchor, context, expandedViewManager, intent), 50);
            }
        });
    }

    /**
     * Opens the app as a bubble through BubbleController, falling back to a regular launch
     * when the SystemUI internals differ from the expected ones.
     */
    private static void openBubble(View anchor, Context context, Object expandedViewManager, Intent intent) {
        try {
            Object controller = XposedHelpers.getObjectField(expandedViewManager, "$controller");
            Object bubbleData = XposedHelpers.getObjectField(controller, "mBubbleData");

            Method getOrCreate = null;
            for (Method m : bubbleData.getClass().getDeclaredMethods()) {
                Class<?>[] types = m.getParameterTypes();
                if (m.getName().equals("getOrCreateBubble") && types.length == 2
                        && types[0] == Intent.class && types[1] == UserHandle.class) {
                    getOrCreate = m;
                    break;
                }
            }
            Method expand = null;
            for (Method m : controller.getClass().getDeclaredMethods()) {
                if (m.getName().equals("expandStackAndSelectAppBubble") && m.getParameterTypes().length >= 1) {
                    expand = m;
                    break;
                }
            }
            if (getOrCreate == null || expand == null) {
                throw new NoSuchMethodException("getOrCreateBubble/expandStackAndSelectAppBubble");
            }
            getOrCreate.setAccessible(true);
            expand.setAccessible(true);

            Intent bubbleIntent = new Intent(intent);
            if (bubbleIntent.getPackage() == null && bubbleIntent.getComponent() != null) {
                bubbleIntent.setPackage(bubbleIntent.getComponent().getPackageName());
            }
            log("AllAppsOverflowMod: opening bubble for " + bubbleIntent);
            Object bubble = getOrCreate.invoke(bubbleData, bubbleIntent, Process.myUserHandle());
            Object[] args = new Object[expand.getParameterTypes().length];
            args[0] = bubble;
            expand.invoke(controller, args);
            // Re-check the window position while the selection and the keyboard settle
            final Object finalController = controller;
            for (long delay : new long[]{60, 200, 450, 900, 1600}) {
                anchor.postDelayed(() -> ReverseBubbleLayoutMod.settleExpandedView(finalController), delay);
            }
        } catch (Throwable t) {
            logE("AllAppsOverflowMod: bubble launch failed, starting normally", t);
            try {
                context.startActivity(intent);
            } catch (Throwable t2) {
                logE("AllAppsOverflowMod: normal launch failed", t2);
            }
        }
    }

    /**
     * Matches the opaque base of the search field to the current panel color, and makes its
     * corners concentric with the panel: panel corner radius minus the gap around the field.
     */
    private static void updateSearchBackground(View search) {
        if (search instanceof EditText) applySearchColors((EditText) search);
        if (!(search.getBackground() instanceof LayerDrawable)) return;
        LayerDrawable layers = (LayerDrawable) search.getBackground();
        GradientDrawable base = (GradientDrawable) layers.getDrawable(0);
        GradientDrawable pill = (GradientDrawable) layers.getDrawable(1);
        int color = pill.getColor() != null ? (pill.getColor().getDefaultColor() | 0xFF000000) : panelColor(search);
        if (base.getColor() == null || base.getColor().getDefaultColor() != color) {
            base.setColor(color);
        }
        float radius = SEARCH_FIELD_RADIUS;
        if (base.getCornerRadius() != radius) {
            base.setCornerRadius(radius);
            pill.setCornerRadius(radius);
        }
    }

    /**
     * Current night mode, from the system configuration: right after a light / dark switch the
     * Resources of SystemUI's views can still carry the previous uiMode.
     */
    static boolean isDark(Context context) {
        return (android.content.res.Resources.getSystem().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /** Context whose resources use the current night mode, to resolve night-qualified colors. */
    private static Context currentModeContext(Context context) {
        android.content.res.Configuration config =
                new android.content.res.Configuration(context.getResources().getConfiguration());
        int night = android.content.res.Resources.getSystem().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        if ((config.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == night) return context;
        config.uiMode = (config.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK) | night;
        return context.createConfigurationContext(config);
    }

    private static android.graphics.Typeface sBodyTypeface;
    private static android.graphics.Typeface sBoldTypeface;

    private static android.graphics.Typeface resolveSystemTypeface(Context context, String configKey, String... families) {
        try {
            int resId = context.getResources().getIdentifier(configKey, "string", "android");
            if (resId != 0) {
                String cfg = context.getString(resId);
                if (cfg != null && !cfg.trim().isEmpty()) {
                    android.graphics.Typeface tf = android.graphics.Typeface.create(cfg.trim(), android.graphics.Typeface.NORMAL);
                    if (tf != null && !tf.equals(android.graphics.Typeface.DEFAULT)) return tf;
                }
            }
        } catch (Throwable ignored) {
        }
        for (String fam : families) {
            try {
                android.graphics.Typeface tf = android.graphics.Typeface.create(fam, android.graphics.Typeface.NORMAL);
                if (tf != null && !tf.equals(android.graphics.Typeface.DEFAULT)) return tf;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /** Pixel's Google Sans body font for Bubble Launcher labels and search input. */
    private static android.graphics.Typeface bodyTypeface(Context context) {
        if (sBodyTypeface == null) {
            android.graphics.Typeface tf = resolveSystemTypeface(context, "config_bodyFontFamily",
                    "google-sans-text", "google-sans");
            sBodyTypeface = tf != null ? tf
                    : android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL);
        }
        return sBodyTypeface;
    }

    /** Pixel's Google Sans bold (weight 700) font for Bubble Launcher section headers. */
    private static android.graphics.Typeface boldTypeface(Context context) {
        if (sBoldTypeface == null) {
            android.graphics.Typeface tf = resolveSystemTypeface(context, "config_headlineFontFamilyBold",
                    "google-sans-text-bold", "google-sans-bold");
            if (tf == null) {
                tf = android.graphics.Typeface.create(bodyTypeface(context), 700, false);
            }
            sBoldTypeface = tf != null ? tf
                    : android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD);
        }
        return sBoldTypeface;
    }

    /** Default Bubble Launcher panel color: darker primary in dark mode, lighter primary in light mode. */
    static int themePrimaryColor(Context context) {
        return context.getColor(isDark(context) ? android.R.color.system_accent1_800
                : android.R.color.system_primary_dark);
    }

    /** Default Bubble Launcher text color paired with themePrimaryColor. */
    static int themeOnPrimaryColor(Context context) {
        return context.getColor(isDark(context) ? android.R.color.system_on_surface_dark
                : android.R.color.system_on_surface_light);
    }

    private static boolean isCustomPanelColorEnabled() {
        try {
            if (dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs != null) {
                return dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getBoolean(
                        "all_apps_custom_color_enabled",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("all_apps_custom_color_enabled"));
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** Panel ARGB color (custom picker color/role or Material 3 primary tinted for blur). */
    static int resolvePanelArgb(Context context) {
        if (isCustomPanelColorEnabled()) {
            try {
                int stored = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getInt(
                        "all_apps_custom_color",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("all_apps_custom_color"));
                String role = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getString(
                        "all_apps_custom_color_role",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("all_apps_custom_color_role"));
                return dev.beyman.pixeltaskbarenabler.utils.ThemeColorRoles.resolveArgb(
                        context, role, isDark(context), stored);
            } catch (Throwable ignored) {
            }
        }
        return (BLUR_TINT_ALPHA << 24) | (themePrimaryColor(context) & 0x00FFFFFF);
    }

    /** Opaque RGB version of the resolved Bubble Launcher panel color. */
    static int resolvePanelSolidColor(Context context) {
        return 0xFF000000 | (resolvePanelArgb(context) & 0x00FFFFFF);
    }

    /** Text color for Bubble Launcher labels, headers, and search input. */
    static int resolveTextColor(Context context) {
        try {
            if (dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs != null
                    && dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getBoolean(
                            "all_apps_custom_text_color_enabled",
                            dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getBoolean("all_apps_custom_text_color_enabled"))) {
                int stored = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getInt(
                        "all_apps_custom_text_color",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("all_apps_custom_text_color"));
                String role = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getString(
                        "all_apps_custom_text_color_role",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getString("all_apps_custom_text_color_role"));
                return dev.beyman.pixeltaskbarenabler.utils.ThemeColorRoles.resolveArgb(
                        context, role, isDark(context), stored);
            }
        } catch (Throwable ignored) {
        }
        if (isCustomPanelColorEnabled()) {
            int bg = resolvePanelSolidColor(context);
            return android.graphics.Color.luminance(bg) >= 0.45f
                    ? context.getColor(android.R.color.system_on_surface_light)
                    : context.getColor(android.R.color.system_on_surface_dark);
        }
        return themeOnPrimaryColor(context);
    }

    private static int multiplyAlpha(int argb, float factor) {
        int a = Math.max(0, Math.min(255, Math.round(((argb >>> 24) & 0xFF) * factor)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    /**
     * Re-applies every color of the all apps window for the current light / dark mode: panel
     * background, search field, labels and divider. Stock code resolves some of them through
     * Resources that may not have the new uiMode yet, so this runs again a moment later too.
     */
    static void refreshTheme(View container, boolean fromSystemUi) {
        try {
            View root = container.findViewWithTag(GRID_TAG);
            if (!(root instanceof ViewGroup)) return;
            EditText search = searchOf((ViewGroup) root);
            GridView grid = gridOf((ViewGroup) root);
            if (search == null || grid == null) return;
            View expandedView = null;
            for (View v = container; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
                if (v.getClass().getName().endsWith(".BubbleExpandedView")) {
                    expandedView = v;
                    break;
                }
            }
            int panel = resolvePanelArgb(container.getContext());
            if (expandedView != null) {
                try {
                    XposedHelpers.callMethod(expandedView, "applyThemeAttrs");
                } catch (Throwable t) {
                    logE("AllAppsOverflowMod: failed to refresh expandedView theme attrs", t);
                }
            }
            container.setTag(PANEL_COLOR_TAG, panel);
            applyPanelBackground(container);
            updateSearchBackground(search);
            View loaderView = root.findViewWithTag(LOADER_TAG);
            if (loaderView instanceof android.widget.ProgressBar) {
                ((android.widget.ProgressBar) loaderView).setIndeterminateTintList(
                        android.content.res.ColorStateList.valueOf(resolveTextColor(container.getContext())));
            }
            if (grid.getAdapter() instanceof AppsAdapter) {
                AppsAdapter adapter = (AppsAdapter) grid.getAdapter();
                adapter.refreshColors();
                adapter.notifyDataSetChanged();
            }
            grid.invalidateViews();
        } catch (Throwable t) {
            logE("AllAppsOverflowMod: failed to refresh the theme", t);
        }
    }

    private static final int BLUR_TAG = 0x7f5e0003;
    private static final int PANEL_COLOR_TAG = 0x7f5e0004;
    private static final int BLUR_LISTENER_TAG = 0x7f5e0005;
    /** Blur radius of what is behind the all apps window. */
    private static final int BLUR_RADIUS_DP = 50;
    /** Opacity of the theme background tint over the blur (0-255). */
    private static final int BLUR_TINT_ALPHA = 0xA6;

    private static View expandedViewOf(View container) {
        for (View v = container; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v.getClass().getName().endsWith(".BubbleExpandedView")) return v;
        }
        return null;
    }

    private static int allAppsBlurRadiusDp() {
        try {
            if (dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs != null) {
                int val = dev.beyman.pixeltaskbarenabler.xposed.XPrefs.Xprefs.getInt(
                        "all_apps_blur_radius",
                        dev.beyman.pixeltaskbarenabler.utils.DefaultSettings.getInt("all_apps_blur_radius"));
                return Math.max(0, Math.min(60, val));
            }
        } catch (Throwable ignored) {
        }
        return BLUR_RADIUS_DP;
    }

    private static boolean isBlurEnabled(Context context) {
        if (allAppsBlurRadiusDp() <= 0) return false;
        try {
            android.view.WindowManager wm = context.getSystemService(android.view.WindowManager.class);
            return wm != null && wm.isCrossWindowBlurEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Android 17 style frosted panel: the content behind the bubble window, blurred
     * (ViewRootImpl.createBackgroundBlurDrawable(), as SystemUI's own dialogs do), under a
     * translucent tint of the panel color. Falls back to the opaque panel color when cross-window
     * blur is off (e.g. battery saver) or the view isn't attached yet.
     */
    static void applyPanelBackground(View container) {
        try {
            Context ctx = container.getContext();
            Object stored = container.getTag(PANEL_COLOR_TAG);
            int panelArgb = stored instanceof Integer ? (Integer) stored : resolvePanelArgb(ctx);
            int solidPanel = 0xFF000000 | (panelArgb & 0x00FFFFFF);
            View expandedView = expandedViewOf(container);
            float radius = expandedView != null ? XposedHelpers.getFloatField(expandedView, "mCornerRadius") : 0f;

            boolean blurred = false;
            Object viewRoot = XposedHelpers.callMethod(container, "getViewRootImpl");
            if (viewRoot != null && isBlurEnabled(ctx)) {
                Object blur = container.getTag(BLUR_TAG);
                // A blur drawable belongs to one ViewRootImpl: recreate it if the window changed
                if (!(blur instanceof Drawable) || container.getTag(BLUR_TAG + 0x100) != viewRoot) {
                    blur = XposedHelpers.callMethod(viewRoot, "createBackgroundBlurDrawable");
                    container.setTag(BLUR_TAG, blur);
                    container.setTag(BLUR_TAG + 0x100, viewRoot);
                }
                XposedHelpers.callMethod(blur, "setBlurRadius", dp(ctx, allAppsBlurRadiusDp()));
                XposedHelpers.callMethod(blur, "setCornerRadius", radius);
                XposedHelpers.callMethod(blur, "setColor", panelArgb);
                if (container.getBackground() != blur) container.setBackground((Drawable) blur);
                blurred = true;
            }
            if (!blurred) container.setBackgroundColor(solidPanel);

            if (expandedView != null) {
                // The expanded view's window container (BubbleExpandedView.mExpandedViewContainer)
                // is painted by SystemUI with the opaque panel color: keep it clear when blurred
                View windowContainer = (View) XposedHelpers.getObjectField(expandedView, "mExpandedViewContainer");
                if (windowContainer != null) {
                    if (blurred) windowContainer.setBackground(null);
                    else windowContainer.setBackgroundColor(solidPanel);
                }
                expandedView.invalidate();
            }
            watchBlur(container);
        } catch (Throwable t) {
            logE("AllAppsOverflowMod: failed to apply the panel background", t);
            try {
                container.setBackgroundColor(resolvePanelSolidColor(container.getContext()));
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * The blur region follows the drawable's alpha and bounds, not the view's: fade it with the
     * expanded view (expand / collapse animations) and keep it inside the window clips
     * (mTopClip / mBottomClip, used when dragging to collapse and for the IME).
     */
    private static void syncBlur(View container) {
        try {
            Object blur = container.getTag(BLUR_TAG);
            if (!(blur instanceof Drawable) || container.getBackground() != blur) return;
            Drawable drawable = (Drawable) blur;
            // The collapse / expand animations fade and hide BubbleStackView.mExpandedViewContainer,
            // which is an ancestor of the expanded view: every ancestor up to the window root counts
            float alpha = container.isAttachedToWindow() ? 1f : 0f;
            View expandedView = expandedViewOf(container);
            for (View v = container; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
                alpha *= v.getAlpha();
                if (v.getVisibility() != View.VISIBLE) alpha = 0f;
            }
            int alpha255 = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255);
            if (drawable.getAlpha() != alpha255) drawable.setAlpha(alpha255);

            int top = 0, bottom = container.getHeight();
            if (expandedView != null) {
                top = Math.max(0, XposedHelpers.getIntField(expandedView, "mTopClip") - container.getTop());
                bottom -= XposedHelpers.getIntField(expandedView, "mBottomClip");
            }
            android.graphics.Rect bounds = drawable.getBounds();
            if (bottom > top && (bounds.top != top || bounds.bottom != bottom || bounds.right != container.getWidth())) {
                drawable.setBounds(0, top, container.getWidth(), bottom);
            }
        } catch (Throwable t) {
            // Keep the last state; a failure here must not break drawing
        }
    }

    /** Registers the blur sync once per window (re-attaching must not stack listeners). */
    private static void addBlurSync(View container) {
        Object stored = container.getTag(BLUR_LISTENER_TAG + 0x100);
        android.view.ViewTreeObserver.OnPreDrawListener listener;
        if (stored instanceof android.view.ViewTreeObserver.OnPreDrawListener) {
            listener = (android.view.ViewTreeObserver.OnPreDrawListener) stored;
        } else {
            listener = () -> {
                syncBlur(container);
                return true;
            };
            container.setTag(BLUR_LISTENER_TAG + 0x100, listener);
        }
        android.view.ViewTreeObserver observer = container.getViewTreeObserver();
        observer.removeOnPreDrawListener(listener);
        observer.addOnPreDrawListener(listener);
    }

    /** Re-applies the background when attached (blur needs a ViewRootImpl) or blur is toggled. */
    private static void watchBlur(View container) {
        if (container.getTag(BLUR_LISTENER_TAG) != null) return;
        container.setTag(BLUR_LISTENER_TAG, Boolean.TRUE);
        container.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                v.post(() -> applyPanelBackground(v));
                addBlurSync(v);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                // Never leave a blur region behind once the window is gone
                Object blur = v.getTag(BLUR_TAG);
                if (blur instanceof Drawable) {
                    ((Drawable) blur).setAlpha(0);
                    ((Drawable) blur).setBounds(0, 0, 0, 0);
                }
            }
        });
        if (container.isAttachedToWindow()) addBlurSync(container);
        try {
            android.view.WindowManager wm = container.getContext().getSystemService(android.view.WindowManager.class);
            if (wm != null) {
                wm.addCrossWindowBlurEnabledListener(container::post,
                        enabled -> applyPanelBackground(container));
            }
        } catch (Throwable t) {
            logE("AllAppsOverflowMod: failed to watch the cross-window blur state", t);
        }
    }

    /** Refreshes now and once more after the configuration change has fully propagated. */
    static void scheduleThemeRefresh(View container) {
        refreshTheme(container, false);
        container.postDelayed(() -> refreshTheme(container, true), 300);
    }

    /** Secondary text / divider color derived from the resolved Bubble Launcher text color. */
    private static int onSurfaceVariant(Context context) {
        return multiplyAlpha(resolveTextColor(context), 0.72f);
    }

    private static int blendColor(int base, int target, float ratio) {
        int r = Math.round(android.graphics.Color.red(base) * (1f - ratio) + android.graphics.Color.red(target) * ratio);
        int g = Math.round(android.graphics.Color.green(base) * (1f - ratio) + android.graphics.Color.green(target) * ratio);
        int b = Math.round(android.graphics.Color.blue(base) * (1f - ratio) + android.graphics.Color.blue(target) * ratio);
        return android.graphics.Color.rgb(r, g, b);
    }

    /**
     * Search bar colors derived from the resolved Bubble Launcher panel and text colors:
     * pill blends the panel 16% toward text color for crisp separation, text uses resolved text
     * color, and hint/icon use the 72% variant.
     */
    private static void applySearchColors(EditText search) {
        try {
            Context context = search.getContext();
            int panelSolid = resolvePanelSolidColor(context);
            int fg = resolveTextColor(context);
            int fgVariant = onSurfaceVariant(context);
            int pillColor = blendColor(panelSolid, 0xFF000000 | (fg & 0x00FFFFFF), 0.16f);

            if (search.getBackground() instanceof LayerDrawable) {
                GradientDrawable pill = (GradientDrawable) ((LayerDrawable) search.getBackground()).getDrawable(1);
                if (pill.getColor() == null || pill.getColor().getDefaultColor() != pillColor) pill.setColor(pillColor);
            }
            if (search.getCurrentTextColor() != fg) search.setTextColor(fg);
            if (search.getCurrentHintTextColor() != fgVariant) search.setHintTextColor(fgVariant);
            Drawable icon = search.getCompoundDrawablesRelative()[0];
            if (icon == null) icon = search.getCompoundDrawables()[0];
            if (icon != null) icon.setTint(fgVariant);
        } catch (Throwable t) {
            logE("AllAppsOverflowMod: failed to apply the search field colors", t);
        }
    }

    /** Horizontal padding of the overflow container around the search field's root. */
    private static int containerPadding(View search) {
        if (!(search.getParent() instanceof View)) return 0;
        View root = (View) search.getParent();
        if (root.getLeft() > 0) return root.getLeft();
        return root.getParent() instanceof View ? ((View) root.getParent()).getPaddingLeft() : 0;
    }

    /** Background color of the bubble panel: the first opaque color background up the hierarchy. */
    private static int panelColor(View view) {
        for (View v = view; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v.getBackground() instanceof ColorDrawable) {
                int color = ((ColorDrawable) v.getBackground()).getColor();
                if ((color >>> 24) == 0xFF) return color;
            }
        }
        return resolvePanelSolidColor(view.getContext());
    }

    /** Corner radius of the enclosing BubbleExpandedView, or the dialog corner radius fallback. */
    private static float panelCornerRadius(View view) {
        for (View v = view; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v.getClass().getName().endsWith(".BubbleExpandedView")) {
                try {
                    return XposedHelpers.getFloatField(v, "mCornerRadius");
                } catch (Throwable ignored) {
                    break;
                }
            }
        }
        TypedArray a = view.getContext().obtainStyledAttributes(new int[]{android.R.attr.dialogCornerRadius});
        float radius = a.getDimension(0, 0f);
        a.recycle();
        return radius;
    }

    private static String searchHint(Context context) {
        return java.util.Locale.getDefault().getLanguage().equals("es") ? "Buscar apps" : "Search apps";
    }

    private static int dp(Context context, int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }

    /**
     * Material Icons "search" (Round style), drawn from its official 24x24 path so it doesn't
     * depend on the module's resources inside SystemUI.
     */
    private static final class SearchIconDrawable extends Drawable {
        /** google/material-design-icons: src/action/search/materialiconsround/24px.svg */
        private static final String PATH_DATA = "M15.5 14h-.79l-.28-.27c1.2-1.4 1.82-3.31 1.48-5.34"
                + "-.47-2.78-2.79-5-5.59-5.34-4.23-.52-7.79 3.04-7.27 7.27.34 2.8 2.56 5.12 5.34 5.59 "
                + "2.03.34 3.94-.28 5.34-1.48l.27.28v.79l4.25 4.25c.41.41 1.08.41 1.49 0 .41-.41.41-1.08 "
                + "0-1.49L15.5 14zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z";
        private static final float VIEWPORT = 24f;

        private final android.graphics.Path mPath;
        private final android.graphics.Paint mPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int mSize;

        private SearchIconDrawable(android.graphics.Path path, int size) {
            mPath = path;
            mSize = size;
            mPaint.setStyle(android.graphics.Paint.Style.FILL);
            mPaint.setColor(0xFF000000);
        }

        static Drawable create(Context context) {
            try {
                Class<?> parser = Class.forName("android.util.PathParser");
                android.graphics.Path path = (android.graphics.Path) XposedHelpers.callStaticMethod(
                        parser, "createPathFromPathData", PATH_DATA);
                return path == null ? null : new SearchIconDrawable(path, dp(context, 24));
            } catch (Throwable t) {
                logE("AllAppsOverflowMod: failed to build the search icon", t);
                return null;
            }
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect bounds = getBounds();
            int save = canvas.save();
            canvas.translate(bounds.left, bounds.top);
            canvas.scale(bounds.width() / VIEWPORT, bounds.height() / VIEWPORT);
            canvas.drawPath(mPath, mPaint);
            canvas.restoreToCount(save);
        }

        @Override
        public void setTintList(android.content.res.ColorStateList tint) {
            if (tint != null) {
                mPaint.setColor(tint.getDefaultColor());
                invalidateSelf();
            }
        }

        @Override
        public void setAlpha(int alpha) {
            mPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            mPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }

        @Override
        public int getIntrinsicWidth() {
            return mSize;
        }

        @Override
        public int getIntrinsicHeight() {
            return mSize;
        }
    }

    /**
     * Separator between the recent and the all apps sections, like Pixel Launcher's AppsDividerView:
     * a 128dp x 2dp rounded line with 8dp vertical margins, in the drag handle color
     * (onSurfaceVariant), centered on the grid. The cell sits in the first column and draws over
     * the empty cells of its row.
     */
    private static final class DividerCell extends View {
        private final android.graphics.Paint mPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int mLineWidth;
        private final int mLineHeight;

        DividerCell(Context context) {
            super(context);
            mLineWidth = dp(context, 128);
            mLineHeight = dp(context, 2);
            setMinimumHeight(dividerRowHeight(context));
        }

        static int dividerRowHeight(Context context) {
            return dp(context, 2) + dp(context, 8) * 2;
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            mPaint.setColor(onSurfaceVariant(getContext()));
            View grid = getParent() instanceof View ? (View) getParent() : this;
            float centerX = grid.getWidth() / 2f - getLeft();
            float top = (getHeight() - mLineHeight) / 2f;
            canvas.drawRoundRect(centerX - mLineWidth / 2f, top, centerX + mLineWidth / 2f, top + mLineHeight,
                    mLineHeight / 2f, mLineHeight / 2f, mPaint);
        }
    }

    private static boolean isSpanish() {
        return java.util.Locale.getDefault().getLanguage().equals("es");
    }

    /**
     * Section title ("Recent" / "All apps"): a cell in the first column that draws its text from
     * the left edge of the grid, over the empty cells of its row (like the divider).
     */
    private static final class HeaderCell extends View {
        private final android.graphics.Paint mPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private String mText = "";

        HeaderCell(Context context) {
            super(context);
            mPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14,
                    context.getResources().getDisplayMetrics()));
            mPaint.setTypeface(boldTypeface(context));
            setMinimumHeight(headerRowHeight(context));
        }

        static int headerRowHeight(Context context) {
            return dp(context, 36);
        }

        void setText(String text) {
            if (!text.equals(mText)) {
                mText = text;
                invalidate();
            }
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            mPaint.setColor(onSurfaceVariant(getContext()));
            View grid = getParent() instanceof View ? (View) getParent() : this;
            // Same left edge as the first column of icons, plus a small inset
            float startX = grid.getPaddingLeft() + dp(getContext(), 12) - getLeft();
            android.graphics.Paint.FontMetrics fm = mPaint.getFontMetrics();
            float baseline = getHeight() / 2f - (fm.ascent + fm.descent) / 2f + dp(getContext(), 4);
            canvas.drawText(mText, startX, baseline, mPaint);
        }
    }

    private static final class Header {
        final String text;

        Header(String text) {
            this.text = text;
        }
    }

    /**
     * Apps grid with an optional "recent bubbles" section on top, then a divider row and the rest
     * of the apps (recent ones are not repeated). GridView takes each row's height from one of its
     * cells, so every filler cell has the height of its row. While searching, a single filtered
     * list is shown (recent apps first).
     */
    /** Corner radius of the pressed / focused highlight of an app cell. */
    private static final int CELL_RIPPLE_RADIUS_DP = 16;

    /** Pressed state color: onSurface at 12% (Material 3 pressed state layer). */
    private static android.content.res.ColorStateList rippleColor(Context context) {
        return android.content.res.ColorStateList.valueOf((resolveTextColor(context) & 0x00FFFFFF) | 0x1F000000);
    }

    /** Ripple limited to a rounded rect slightly inset from the cell bounds. */
    private static final int LOADER_TAG = 0x7f5e0008;

    private static Drawable rippleBackground(Context context, android.content.res.ColorStateList color) {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.RECTANGLE);
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(context, CELL_RIPPLE_RADIUS_DP));
        int inset = dp(context, 2);
        return new android.graphics.drawable.RippleDrawable(color, null,
                new android.graphics.drawable.InsetDrawable(mask, inset));
    }

    private static final class AppsAdapter extends BaseAdapter {
        private static final int TYPE_APP = 0;
        private static final int TYPE_DIVIDER = 1;
        private static final int TYPE_EMPTY_DIVIDER = 2;
        private static final int TYPE_EMPTY_APP = 3;
        private static final int TYPE_HEADER = 4;
        private static final int TYPE_EMPTY_HEADER = 5;
        private static final Object EMPTY_HEADER = new Object();
        private static final Object DIVIDER = new Object();
        private static final Object EMPTY_DIVIDER = new Object();
        private static final Object EMPTY_APP = new Object();

        private final Context mContext;
        private final List<AppEntry> mAllEntries;
        private final List<AppEntry> mRecentEntries = new ArrayList<>();
        private final List<Object> mItems = new ArrayList<>();
        private AppEntry mBestMatch;

        private int mColumns = 4;
        private String mQuery = "";
        private int mOnSurfaceColor;
        private int mRippleColorInt;
        private android.content.res.ColorStateList mRippleColorList;

        AppsAdapter(Context context, List<AppEntry> entries) {
            mContext = context;
            mAllEntries = entries;
            refreshColors();
            rebuild();
        }

        void refreshColors() {
            mOnSurfaceColor = resolveTextColor(mContext);
            int ripple = (mOnSurfaceColor & 0x00FFFFFF) | 0x1F000000;
            if (mRippleColorList == null || mRippleColorInt != ripple) {
                mRippleColorInt = ripple;
                mRippleColorList = android.content.res.ColorStateList.valueOf(ripple);
            }
        }

        private static String packageOf(AppEntry entry) {
            return entry.intent.getPackage();
        }

        /** Recently opened bubble packages, most recent first; at most two rows are shown. */
        void setRecentPackages(List<String> packages, int columns) {
            int cols = Math.max(1, columns);
            List<AppEntry> recent = new ArrayList<>();
            for (String pkg : packages) {
                if (recent.size() >= cols * 2) break;
                for (AppEntry entry : mAllEntries) {
                    if (pkg.equals(packageOf(entry))) {
                        recent.add(entry);
                        break;
                    }
                }
            }
            if (cols == mColumns && recent.equals(mRecentEntries)) return;
            mColumns = cols;
            mRecentEntries.clear();
            mRecentEntries.addAll(recent);
            rebuild();
        }

        void filter(String query) {
            mQuery = query.trim().toLowerCase();
            rebuild();
        }

        private void padRow(Object filler) {
            while (mItems.size() % mColumns != 0) mItems.add(filler);
        }

        private void rebuild() {
            mItems.clear();
            java.util.Set<String> recentPackages = new java.util.HashSet<>();
            for (AppEntry entry : mRecentEntries) recentPackages.add(packageOf(entry));

            mBestMatch = null;
            if (!mQuery.isEmpty()) {
                List<AppEntry> results = new ArrayList<>();
                for (AppEntry entry : mRecentEntries) {
                    if (entry.label.toLowerCase().contains(mQuery)) results.add(entry);
                }
                for (AppEntry entry : mAllEntries) {
                    if (!recentPackages.contains(packageOf(entry)) && entry.label.toLowerCase().contains(mQuery)) {
                        results.add(entry);
                    }
                }
                if (!results.isEmpty()) mBestMatch = results.get(0);
                // Bottom-up: rank 1 at the bottom-left (next to the field), following ranks to the
                // right and then on the rows above. Rows are laid out in reverse order and the last
                // (partial) one is padded so every row stays aligned to the left.
                int rows = (results.size() + mColumns - 1) / mColumns;
                for (int row = rows - 1; row >= 0; row--) {
                    int end = Math.min(results.size(), (row + 1) * mColumns);
                    for (int i = row * mColumns; i < end; i++) mItems.add(results.get(i));
                    padRow(EMPTY_APP);
                }
            } else if (mRecentEntries.isEmpty()) {
                mItems.add(new Header(isSpanish() ? "Todas las apps" : "All apps"));
                padRow(EMPTY_HEADER);
                mItems.addAll(mAllEntries);
            } else {
                // Apps recently opened as bubbles (active + dismissed ones), most recent first
                mItems.add(new Header(isSpanish() ? "Burbujas recientes" : "Recent bubbles"));
                padRow(EMPTY_HEADER);
                mItems.addAll(mRecentEntries);
                padRow(EMPTY_APP);
                mItems.add(DIVIDER);
                padRow(EMPTY_DIVIDER);
                // Every other installed app: the recent ones above are not repeated here
                mItems.add(new Header(isSpanish() ? "Otras apps" : "Other apps"));
                padRow(EMPTY_HEADER);
                for (AppEntry entry : mAllEntries) {
                    if (!recentPackages.contains(packageOf(entry))) mItems.add(entry);
                }
            }
            notifyDataSetChanged();
        }

        /** App at the position, or null for the divider and filler cells. */
        AppEntry getEntry(int position) {
            Object item = mItems.get(position);
            return item instanceof AppEntry ? (AppEntry) item : null;
        }

        /** Best search result (bottom-left cell), or the first app when not searching. */
        AppEntry bestMatch() {
            if (mBestMatch != null) return mBestMatch;
            for (Object item : mItems) {
                if (item instanceof AppEntry) return (AppEntry) item;
            }
            return null;
        }

        @Override
        public int getCount() {
            return mItems.size();
        }

        @Override
        public Object getItem(int position) {
            return mItems.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 6;
        }

        @Override
        public int getItemViewType(int position) {
            Object item = mItems.get(position);
            if (item == DIVIDER) return TYPE_DIVIDER;
            if (item == EMPTY_DIVIDER) return TYPE_EMPTY_DIVIDER;
            if (item == EMPTY_APP) return TYPE_EMPTY_APP;
            if (item instanceof Header) return TYPE_HEADER;
            if (item == EMPTY_HEADER) return TYPE_EMPTY_HEADER;
            return TYPE_APP;
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public boolean isEnabled(int position) {
            return getItemViewType(position) == TYPE_APP;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            int type = getItemViewType(position);
            if (type == TYPE_DIVIDER) {
                return convertView != null ? convertView : new DividerCell(mContext);
            }
            if (type == TYPE_HEADER) {
                HeaderCell cell = convertView instanceof HeaderCell ? (HeaderCell) convertView : new HeaderCell(mContext);
                cell.setText(((Header) mItems.get(position)).text);
                return cell;
            }
            if (type == TYPE_EMPTY_HEADER) {
                if (convertView != null) return convertView;
                View filler = new View(mContext);
                filler.setMinimumHeight(HeaderCell.headerRowHeight(mContext));
                return filler;
            }
            if (type == TYPE_EMPTY_DIVIDER) {
                if (convertView != null) return convertView;
                View filler = new View(mContext);
                filler.setMinimumHeight(DividerCell.dividerRowHeight(mContext));
                return filler;
            }

            LinearLayout item;
            AppViewHolder holder;
            if (convertView == null) {
                item = new LinearLayout(mContext);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(Gravity.CENTER_HORIZONTAL);
                item.setBackground(rippleBackground(mContext, mRippleColorList));
                // Set padding AFTER setBackground(), because RippleDrawable/InsetDrawable resets View padding
                int padH = dp(mContext, 8);
                int padV = dp(mContext, 10);
                item.setPadding(padH, padV, padH, padV);

                ImageView icon = new ImageView(mContext);
                int size = dp(mContext, 48);
                item.addView(icon, new LinearLayout.LayoutParams(size, size));

                TextView label = new TextView(mContext);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                label.setTypeface(bodyTypeface(mContext));
                label.setGravity(Gravity.CENTER);
                label.setMaxLines(1);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                label.setTextColor(mOnSurfaceColor);
                LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                labelLp.topMargin = dp(mContext, 4);
                item.addView(label, labelLp);

                holder = new AppViewHolder(icon, label, mOnSurfaceColor, mRippleColorInt);
                item.setTag(holder);
            } else {
                item = (LinearLayout) convertView;
                holder = (AppViewHolder) item.getTag();
            }

            if (type == TYPE_EMPTY_APP) {
                // Same size as an app cell, so the row keeps the app height
                holder.icon.setImageDrawable(null);
                holder.label.setText(" ");
                if (item.getVisibility() != View.INVISIBLE) item.setVisibility(View.INVISIBLE);
                return item;
            }
            if (item.getVisibility() != View.VISIBLE) item.setVisibility(View.VISIBLE);
            if (holder.textColor != mOnSurfaceColor) {
                holder.label.setTextColor(mOnSurfaceColor);
                holder.textColor = mOnSurfaceColor;
            }
            if (holder.rippleColor != mRippleColorInt) {
                if (item.getBackground() instanceof android.graphics.drawable.RippleDrawable) {
                    ((android.graphics.drawable.RippleDrawable) item.getBackground()).setColor(mRippleColorList);
                }
                holder.rippleColor = mRippleColorInt;
            }
            AppEntry entry = (AppEntry) mItems.get(position);
            holder.icon.setImageDrawable(entry.icon);
            holder.label.setText(entry.label);
            return item;
        }

        private static final class AppViewHolder {
            final ImageView icon;
            final TextView label;
            int textColor;
            int rippleColor;

            AppViewHolder(ImageView icon, TextView label, int textColor, int rippleColor) {
                this.icon = icon;
                this.label = label;
                this.textColor = textColor;
                this.rippleColor = rippleColor;
            }
        }
    }
}
