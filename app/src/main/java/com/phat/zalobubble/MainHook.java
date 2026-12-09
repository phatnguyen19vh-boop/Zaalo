package com.phat.zalobubble;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowInsets;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    private static final String TAG = "[ZaloBubbleMod] ";
    private static final String PKG_SYSTEMUI = "com.android.systemui";
    private static final String PKG_ZALO = "com.zing.zalo";

    // Thong so doc tu Settings.System (chinh bang zb_config.sh trong MT Manager)
    private static volatile int cfgTopMargin = 8;        // zb_top_margin: mep tren icon cach status bar (px)
    private static volatile int cfgGap = 10;             // zb_gap: khoang ho giua day icon va khung chat (px, cho phep am)
    private static volatile int cfgBottomMargin = 65;    // zb_bottom_margin: dem day chong cat thanh go chu (px)
    private static volatile float cfgIconRadius = 44f;   // zb_icon_radius: bo goc 2 o icon phia tren (px)
    private static volatile float cfgFrameRadius = 110f; // zb_frame_radius: bo goc khung chat (px, tang giam tu do)
    private static volatile int cfgTopBarHeight = 32;    // zb_top_bar: chieu cao vung xam phia tren tieu de chat (px)
    private static volatile int cfgSidePadding = 16;     // zb_side_padding: le ngang 2 ben khung chat (px)

    private static volatile boolean sysSettingsInit = false;
    private static volatile boolean zaloSettingsInit = false;
    // Chi do tu BadgedImageView (tranh bi mBubbleContainer cao ~225px day tut khung chat xuong 387px)
    private static volatile int lastBubbleIconHeight = 168;

    // Co lap chat che trong SystemUI: Chi ap dung cho doi tuong cua he thong Bubble
    private static final Map<Object, Boolean> bubbleTaskViews =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> bubbleTaskControllers =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> bubbleSurfaceControls =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> bubbleTaskTokens =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile WeakReference<Object> lastStackObjRef = new WeakReference<>(null);
    private static volatile WeakReference<Object> lastExpandedObjRef = new WeakReference<>(null);

    // Trang thai rieng cho ZaloBubbleActivity (khong dung Zalo toan man hinh)
    private static final Map<View, WeakReference<Activity>> zaloDecorToActivity =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Integer> zaloActionBarOrigTop =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Integer> zaloPaddedViewOrigTop =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile WeakReference<View> lastZaloBubbleDecor = new WeakReference<>(null);
    private static volatile WeakReference<View> lastZaloActionBar = new WeakReference<>(null);

    private static final Set<String> loggedOnce = Collections.newSetFromMap(new ConcurrentHashMap<>());

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (PKG_SYSTEMUI.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "v5.0: Nap thanh cong vao SystemUI (chi ap dung cho Bubble)");
            hookSystemUI(lpparam.classLoader);
        } else if (PKG_ZALO.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "v5.0: Nap thanh cong vao Zalo");
            hookZaloBubble(lpparam.classLoader);
        }
    }

    // ==================== DOC THONG SO TU SETTINGS.SYSTEM ====================

    private void ensureSystemSettings(Context rawCtx) {
        if (rawCtx == null || sysSettingsInit) return;
        Context ctx = rawCtx.getApplicationContext() != null ? rawCtx.getApplicationContext() : rawCtx;
        synchronized (MainHook.class) {
            if (sysSettingsInit) return;
            sysSettingsInit = true;
            try {
                final ContentResolver cr = ctx.getContentResolver();
                initKey(cr, "zb_top_margin", cfgTopMargin);
                initKey(cr, "zb_gap", cfgGap);
                initKey(cr, "zb_bottom_margin", cfgBottomMargin);
                initKey(cr, "zb_icon_radius", (int) cfgIconRadius);
                initKey(cr, "zb_frame_radius", (int) cfgFrameRadius);
                initKey(cr, "zb_top_bar", cfgTopBarHeight);
                initKey(cr, "zb_side_padding", cfgSidePadding);
                readAllKeys(cr, true);

                cr.registerContentObserver(Settings.System.CONTENT_URI, true,
                        new ContentObserver(new Handler(Looper.getMainLooper())) {
                            @Override
                            public void onChange(boolean selfChange, Uri uri) {
                                if (readAllKeys(cr, false)) {
                                    refreshLiveSystemUIViews();
                                }
                            }
                        });
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Loi Settings SystemUI: " + t.getMessage());
            }
        }
    }

    private void initKey(ContentResolver cr, String k, int def) {
        try {
            if (Settings.System.getString(cr, k) == null) Settings.System.putInt(cr, k, def);
        } catch (Throwable ignored) {}
    }

    private boolean readAllKeys(ContentResolver cr, boolean forceLog) {
        try {
            int nTop = Settings.System.getInt(cr, "zb_top_margin", cfgTopMargin);
            int nGap = Settings.System.getInt(cr, "zb_gap", cfgGap);
            int nBot = Settings.System.getInt(cr, "zb_bottom_margin", cfgBottomMargin);
            float nIcon = Settings.System.getInt(cr, "zb_icon_radius", (int) cfgIconRadius);
            float nFrame = Settings.System.getInt(cr, "zb_frame_radius", (int) cfgFrameRadius);
            int nBar = Settings.System.getInt(cr, "zb_top_bar", cfgTopBarHeight);
            int nPad = Settings.System.getInt(cr, "zb_side_padding", cfgSidePadding);

            boolean changed = forceLog
                    || nTop != cfgTopMargin || nGap != cfgGap || nBot != cfgBottomMargin
                    || nIcon != cfgIconRadius || nFrame != cfgFrameRadius
                    || nBar != cfgTopBarHeight || nPad != cfgSidePadding;

            cfgTopMargin = nTop;
            cfgGap = nGap;
            cfgBottomMargin = nBot;
            cfgIconRadius = nIcon;
            cfgFrameRadius = nFrame;
            cfgTopBarHeight = nBar;
            cfgSidePadding = nPad;

            if (changed) {
                XposedBridge.log(TAG + "v5.0 Config: top=" + cfgTopMargin + ", gap=" + cfgGap
                        + ", topBar=" + cfgTopBarHeight + ", bot=" + cfgBottomMargin
                        + ", iconR=" + (int) cfgIconRadius + ", frameR=" + (int) cfgFrameRadius
                        + ", pad=" + cfgSidePadding);
            }
            return changed;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void refreshLiveSystemUIViews() {
        try {
            final Object stackObj = lastStackObjRef.get();
            if (stackObj instanceof View) {
                ((View) stackObj).post(() -> {
                    styleStack(stackObj);
                    ((View) stackObj).requestLayout();
                });
            }
            final Object expObj = lastExpandedObjRef.get();
            if (expObj instanceof ViewGroup) {
                final ViewGroup root = (ViewGroup) expObj;
                root.post(() -> {
                    styleExpandedView(expObj, root);
                    try { XposedHelpers.callMethod(expObj, "updateHeight"); } catch (Throwable ignored) {}
                    root.requestLayout();
                });
            }
        } catch (Throwable ignored) {}
    }

    private void ensureZaloSettings(Context rawCtx) {
        if (rawCtx == null || zaloSettingsInit) return;
        Context ctx = rawCtx.getApplicationContext() != null ? rawCtx.getApplicationContext() : rawCtx;
        synchronized (MainHook.class) {
            if (zaloSettingsInit) return;
            zaloSettingsInit = true;
            try {
                final ContentResolver cr = ctx.getContentResolver();
                cfgTopBarHeight = Settings.System.getInt(cr, "zb_top_bar", cfgTopBarHeight);
                cr.registerContentObserver(Settings.System.getUriFor("zb_top_bar"), false,
                        new ContentObserver(new Handler(Looper.getMainLooper())) {
                            @Override
                            public void onChange(boolean selfChange) {
                                try {
                                    int nBar = Settings.System.getInt(cr, "zb_top_bar", cfgTopBarHeight);
                                    if (nBar != cfgTopBarHeight) {
                                        cfgTopBarHeight = nBar;
                                        XposedBridge.log(TAG + "Zalo cap nhat zb_top_bar=" + cfgTopBarHeight);
                                        refreshLiveZaloBubble();
                                    }
                                } catch (Throwable ignored) {}
                            }
                        });
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Loi Settings Zalo: " + t.getMessage());
            }
        }
    }

    private void refreshLiveZaloBubble() {
        final View decor = lastZaloBubbleDecor.get();
        if (decor != null) {
            decor.post(() -> {
                Activity act = resolveActivityFromDecor(decor);
                if (act != null && isActivityBubble(act)) {
                    compactBubbleTopPadding(decor);
                    decor.requestApplyInsets();
                    decor.requestLayout();
                }
            });
        }
        final View ab = lastZaloActionBar.get();
        if (ab != null) {
            ab.post(ab::requestLayout);
        }
    }

    // ==================== DANG KY DOI TUONG RIENG CUA BUBBLE ====================

    private void registerBubbleTaskObjects(Object expObj) {
        if (expObj == null) return;
        try {
            Object tv = XposedHelpers.getObjectField(expObj, "mTaskView");
            if (tv != null) registerTaskView(tv);
        } catch (Throwable ignored) {}
    }

    private void registerTaskView(Object tv) {
        if (tv == null) return;
        bubbleTaskViews.put(tv, Boolean.TRUE);
        Object ctrl = null;
        try { ctrl = XposedHelpers.getObjectField(tv, "mTaskViewTaskController"); } catch (Throwable ignored) {}
        if (ctrl == null) {
            try { ctrl = XposedHelpers.callMethod(tv, "getController"); } catch (Throwable ignored) {}
        }
        if (ctrl != null) {
            bubbleTaskControllers.put(ctrl, Boolean.TRUE);
            extractLeashAndToken(ctrl);
        }
    }

    private boolean isBubbleTaskView(Object tv) {
        if (tv == null) return false;
        if (bubbleTaskViews.containsKey(tv)) return true;
        if (tv instanceof View) {
            ViewParent p = ((View) tv).getParent();
            int depth = 0;
            while (p != null && depth++ < 4) {
                if (p.getClass().getName().contains("BubbleExpandedView")) {
                    registerTaskView(tv);
                    return true;
                }
                p = p.getParent();
            }
        }
        return false;
    }

    private void extractLeashAndToken(Object ctrl) {
        if (ctrl == null) return;
        try {
            Object leash = XposedHelpers.getObjectField(ctrl, "mTaskLeash");
            if (leash != null) bubbleSurfaceControls.put(leash, Boolean.TRUE);
        } catch (Throwable ignored) {}
        try {
            Object token = XposedHelpers.getObjectField(ctrl, "mTaskToken");
            if (token != null) bubbleTaskTokens.put(token, Boolean.TRUE);
        } catch (Throwable ignored) {}
        try {
            Object taskInfo = XposedHelpers.getObjectField(ctrl, "mTaskInfo");
            if (taskInfo != null) {
                Object token = XposedHelpers.getObjectField(taskInfo, "token");
                if (token != null) bubbleTaskTokens.put(token, Boolean.TRUE);
            }
        } catch (Throwable ignored) {}
    }

    private int computeTargetIconTop() {
        return Math.max(0, getStatusBarH() + cfgTopMargin);
    }

    private int computeTargetChatTop() {
        int top = computeTargetIconTop() + lastBubbleIconHeight + cfgGap;
        return Math.max(getStatusBarH() + 40, top);
    }

    // ==================== HOOK SYSTEMUI (CHI BUBBLE) ====================

    private void hookSystemUI(ClassLoader cl) {
        // 1. BubblePositioner: Tinh truc tiep toa do Y va chieu cao chuan (khong dung cache lech)
        try {
            Class<?> posCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BubblePositioner", cl);
            if (posCls != null) {
                XposedBridge.hookAllMethods(posCls, "getExpandedBubbleXY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.getResult() instanceof PointF) {
                            ((PointF) p.getResult()).y = computeTargetIconTop();
                        }
                    }
                });

                XposedBridge.hookAllMethods(posCls, "getExpandedViewY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        int targetY = computeTargetChatTop();
                        Object r = p.getResult();
                        if (r instanceof Float) p.setResult((float) targetY);
                        else if (r instanceof Integer) p.setResult(targetY);
                    }
                });

                XC_MethodHook hHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        int chatTop = computeTargetChatTop();
                        int maxH = Math.max(800, getScreenH() - chatTop - cfgBottomMargin);
                        if (p.getResult() instanceof Float) p.setResult((float) maxH);
                        else if (p.getResult() instanceof Integer) p.setResult(maxH);
                    }
                };
                XposedBridge.hookAllMethods(posCls, "getExpandedViewHeight", hHook);
                XposedBridge.hookAllMethods(posCls, "getMaxExpandedViewHeight", hHook);

                XposedBridge.hookAllMethods(posCls, "getExpandedViewContainerPadding", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (cfgSidePadding < 0) return;
                        if (p.getResult() instanceof int[]) {
                            int[] pad = (int[]) p.getResult();
                            if (pad.length >= 4) {
                                pad[0] = cfgSidePadding;
                                pad[2] = cfgSidePadding;
                                p.setResult(pad);
                            }
                        }
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi Positioner: " + t.getMessage());
        }

        // 2. BubbleStackView: Can chinh hang icon bong bong phia tren
        try {
            Class<?> stackCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BubbleStackView", cl);
            if (stackCls != null) {
                XC_MethodHook sHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof ViewGroup) {
                            lastStackObjRef = new WeakReference<>(p.thisObject);
                            ensureSystemSettings(((ViewGroup) p.thisObject).getContext());
                            styleStack(p.thisObject);
                        }
                    }
                };
                XposedBridge.hookAllMethods(stackCls, "showExpandedView", sHook);
                XposedBridge.hookAllMethods(stackCls, "updateExpandedBubble", sHook);
                XposedBridge.hookAllMethods(stackCls, "setExpanded", sHook);
                XposedBridge.hookAllMethods(stackCls, "onLayout", sHook);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi StackView: " + t.getMessage());
        }

        // 3. BadgedImageView: Hook dung lop khai bao draw() de cat goc + do dung chieu cao icon
        try {
            final Class<?> iconCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BadgedImageView", cl);
            if (iconCls != null) {
                XC_MethodHook iHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof View) {
                            View v = (View) p.thisObject;
                            ensureSystemSettings(v.getContext());
                            int h = v.getHeight();
                            if (h > 60 && h < 240) {
                                lastBubbleIconHeight = h;
                            }
                            roundIconDeep(v, 0);
                        }
                    }
                };
                XposedBridge.hookAllMethods(iconCls, "onFinishInflate", iHook);
                XposedBridge.hookAllMethods(iconCls, "onSizeChanged", iHook);
                XposedBridge.hookAllMethods(iconCls, "onLayout", iHook);
                XposedBridge.hookAllMethods(iconCls, "setRenderedBubble", iHook);

                Method drawMethod = findDeclaredMethodUp(iconCls, "draw", Canvas.class);
                if (drawMethod != null) {
                    XposedBridge.hookMethod(drawMethod, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            if (cfgIconRadius <= 0f || !iconCls.isInstance(p.thisObject)) return;
                            if (p.args == null || p.args.length == 0 || !(p.args[0] instanceof Canvas)) return;
                            View v = (View) p.thisObject;
                            if (v.getWidth() > 0 && v.getHeight() > 0) {
                                Canvas c = (Canvas) p.args[0];
                                p.setObjectExtra("sc", c.save());
                                Path path = new Path();
                                float r = Math.min(cfgIconRadius, Math.min(v.getWidth(), v.getHeight()) / 2f);
                                path.addRoundRect(new RectF(0f, 0f, v.getWidth(), v.getHeight()), r, r, Path.Direction.CW);
                                c.clipPath(path);
                            }
                        }

                        @Override
                        protected void afterHookedMethod(MethodHookParam p) {
                            Object sc = p.getObjectExtra("sc");
                            if (sc instanceof Integer && p.args != null && p.args.length > 0 && p.args[0] instanceof Canvas) {
                                ((Canvas) p.args[0]).restoreToCount((Integer) sc);
                            }
                        }
                    });
                }
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi BadgedIcon: " + t.getMessage());
        }

        // 4. BubbleExpandedView: Dang ky TaskView/Leash/Token & xoa khoang trong thua phia tren
        try {
            Class<?> expCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BubbleExpandedView", cl);
            if (expCls != null) {
                XC_MethodHook fHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof ViewGroup) {
                            lastExpandedObjRef = new WeakReference<>(p.thisObject);
                            ViewGroup root = (ViewGroup) p.thisObject;
                            ensureSystemSettings(root.getContext());
                            registerBubbleTaskObjects(p.thisObject);
                            styleExpandedView(p.thisObject, root);
                            root.post(() -> {
                                registerBubbleTaskObjects(p.thisObject);
                                styleExpandedView(p.thisObject, root);
                            });
                        }
                    }
                };
                XposedBridge.hookAllMethods(expCls, "onFinishInflate", fHook);
                XposedBridge.hookAllMethods(expCls, "initialize", fHook);
                XposedBridge.hookAllMethods(expCls, "applyThemeAttrs", fHook);
                XposedBridge.hookAllMethods(expCls, "updateHeight", fHook);
                XposedBridge.hookAllMethods(expCls, "update", fHook);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi ExpandedView: " + t.getMessage());
        }

        // 5. Cac lop dung chung (TaskView, SurfaceControl, WCT): CHI chay cho Bubble & bat leash/token som
        hookIsolatedBubbleTaskSurface(cl);
    }

    private void hookIsolatedBubbleTaskSurface(ClassLoader cl) {
        try {
            Class<?> tvCls = XposedHelpers.findClassIfExists("com.android.wm.shell.taskview.TaskView", cl);
            if (tvCls != null) {
                XposedBridge.hookAllMethods(tvCls, "setCornerRadius", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (cfgFrameRadius >= 0f && isBubbleTaskView(p.thisObject)
                                && p.args != null && p.args.length > 0 && p.args[0] instanceof Float) {
                            float oldR = (Float) p.args[0];
                            if (oldR > 0f) p.args[0] = cfgFrameRadius;
                        }
                    }
                });

                XposedBridge.hookAllMethods(tvCls, "setCaptionInsets", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (cfgTopBarHeight < 0 || !isBubbleTaskView(p.thisObject)) return;
                        if (p.args != null && p.args.length > 0 && p.args[0] instanceof Insets) {
                            Insets ins = (Insets) p.args[0];
                            if (ins.top > cfgTopBarHeight) {
                                if (loggedOnce.add("tv_cap:" + ins.top)) {
                                    XposedBridge.log(TAG + "TaskView.setCaptionInsets top: " + ins.top + " -> " + cfgTopBarHeight);
                                }
                                p.args[0] = Insets.of(ins.left, cfgTopBarHeight, ins.right, ins.bottom);
                            }
                        }
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi TaskView: " + t.getMessage());
        }

        try {
            Class<?> ctrlCls = XposedHelpers.findClassIfExists("com.android.wm.shell.taskview.TaskViewTaskController", cl);
            if (ctrlCls != null) {
                // Bat leash & token o BEFORE onTaskAppeared de ap ngay tu frame dau tien
                XposedBridge.hookAllMethods(ctrlCls, "onTaskAppeared", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (bubbleTaskControllers.containsKey(p.thisObject)) {
                            if (p.args != null && p.args.length >= 2) {
                                if (p.args[0] != null) {
                                    try {
                                        Object token = XposedHelpers.getObjectField(p.args[0], "token");
                                        if (token != null) bubbleTaskTokens.put(token, Boolean.TRUE);
                                    } catch (Throwable ignored) {}
                                }
                                if (p.args[1] != null) {
                                    bubbleSurfaceControls.put(p.args[1], Boolean.TRUE);
                                }
                            }
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (bubbleTaskControllers.containsKey(p.thisObject)) {
                            extractLeashAndToken(p.thisObject);
                        }
                    }
                });

                XposedBridge.hookAllMethods(ctrlCls, "setCaptionInsets", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (cfgTopBarHeight < 0 || !bubbleTaskControllers.containsKey(p.thisObject)) return;
                        if (p.args != null && p.args.length > 0 && p.args[0] instanceof Insets) {
                            Insets ins = (Insets) p.args[0];
                            if (ins.top > cfgTopBarHeight) {
                                if (loggedOnce.add("ctrl_cap:" + ins.top)) {
                                    XposedBridge.log(TAG + "TaskController.setCaptionInsets top: " + ins.top + " -> " + cfgTopBarHeight);
                                }
                                p.args[0] = Insets.of(ins.left, cfgTopBarHeight, ins.right, ins.bottom);
                            }
                        }
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi TaskController: " + t.getMessage());
        }

        // Cho phep tang hoac giam FRAME_RADIUS tu do chi rieng cho leash cua Bubble
        try {
            Class<?> scTx = XposedHelpers.findClassIfExists("android.view.SurfaceControl$Transaction", cl);
            if (scTx != null) {
                XposedBridge.hookAllMethods(scTx, "setCornerRadius", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (cfgFrameRadius >= 0f && p.args != null && p.args.length >= 2
                                && p.args[0] != null && p.args[1] instanceof Float
                                && bubbleSurfaceControls.containsKey(p.args[0])) {
                            float oldR = (Float) p.args[1];
                            if (oldR > 0f) p.args[1] = cfgFrameRadius;
                        }
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi SC Transaction: " + t.getMessage());
        }

        try {
            Class<?> wctCls = XposedHelpers.findClassIfExists("android.window.WindowContainerTransaction", cl);
            if (wctCls != null) {
                XposedBridge.hookAllMethods(wctCls, "addInsetsSource", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (cfgTopBarHeight < 0 || p.args == null || p.args.length < 5) return;
                        if (!bubbleTaskTokens.containsKey(p.args[0])) return;
                        if (p.args[3] instanceof Integer && p.args[4] instanceof Rect) {
                            int type = (Integer) p.args[3];
                            Rect frame = (Rect) p.args[4];
                            if (type == WindowInsets.Type.captionBar() && frame != null) {
                                int h = frame.height();
                                if (h > cfgTopBarHeight && h < 260) {
                                    if (loggedOnce.add("wct_cap:" + h)) {
                                        XposedBridge.log(TAG + "WCT.addInsetsSource (Bubble only) h: " + h + " -> " + cfgTopBarHeight);
                                    }
                                    frame.bottom = frame.top + cfgTopBarHeight;
                                }
                            }
                        }
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi WCT: " + t.getMessage());
        }
    }

    private void styleStack(Object stackObj) {
        try {
            boolean exp = false;
            try { exp = XposedHelpers.getBooleanField(stackObj, "mIsExpanded"); } catch (Throwable ignored) {}
            Object cont = XposedHelpers.getObjectField(stackObj, "mBubbleContainer");
            if (cont instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) cont;
                if (exp) {
                    int curTop = vg.getTop();
                    // Tinh them phan dem top cua con dau tien de sat dung vi tri targetIconTop
                    int childOffset = 0;
                    for (int i = 0; i < vg.getChildCount(); i++) {
                        View ch = vg.getChildAt(i);
                        if (ch != null && ch.getVisibility() == View.VISIBLE && ch.getHeight() > 60) {
                            childOffset = Math.max(0, ch.getTop());
                            if (ch.getHeight() < 240) lastBubbleIconHeight = ch.getHeight();
                            break;
                        }
                    }
                    vg.setTranslationY(computeTargetIconTop() - (curTop + childOffset));
                } else {
                    vg.setTranslationY(0f);
                }
                for (int i = 0; i < vg.getChildCount(); i++) {
                    roundIconDeep(vg.getChildAt(i), 0);
                }
            }
        } catch (Throwable ignored) {}
    }

    private void roundIconDeep(View v, int depth) {
        if (v == null || cfgIconRadius <= 0f || depth > 3) return;
        setRoundOutline(v, cfgIconRadius);

        Drawable bg = v.getBackground();
        if (bg instanceof ColorDrawable) {
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(((ColorDrawable) bg).getColor());
            gd.setCornerRadius(cfgIconRadius);
            v.setBackground(gd);
        } else if (bg instanceof GradientDrawable) {
            ((GradientDrawable) bg).setCornerRadius(cfgIconRadius);
        }

        try {
            Object inner = XposedHelpers.getObjectField(v, "mBubbleIcon");
            if (inner instanceof View) roundIconDeep((View) inner, depth + 1);
        } catch (Throwable ignored) {}

        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                roundIconDeep(vg.getChildAt(i), depth + 1);
            }
        }
    }

    private void styleExpandedView(Object expObj, ViewGroup root) {
        try {
            Object ptr = XposedHelpers.getObjectField(expObj, "mPointerView");
            if (ptr instanceof View) {
                View pv = (View) ptr;
                pv.setVisibility(View.GONE);
                ViewGroup.LayoutParams plp = pv.getLayoutParams();
                if (plp != null && plp.height > 0) {
                    plp.height = 0;
                    pv.setLayoutParams(plp);
                }
            }
        } catch (Throwable ignored) {}

        if (root.getPaddingTop() > 0) {
            root.setPadding(root.getPaddingLeft(), 0, root.getPaddingRight(), root.getPaddingBottom());
        }
        ViewGroup.LayoutParams rlp = root.getLayoutParams();
        if (rlp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) rlp;
            if (mlp.topMargin > 0) {
                mlp.topMargin = 0;
                root.setLayoutParams(mlp);
            }
        }

        if (cfgFrameRadius < 0f) return;
        float r = cfgFrameRadius;
        try { XposedHelpers.setFloatField(expObj, "mCornerRadius", r); } catch (Throwable ignored) {}
        try {
            Object tv = XposedHelpers.getObjectField(expObj, "mTaskView");
            if (tv != null) {
                try { XposedHelpers.callMethod(tv, "setCornerRadius", r); } catch (Throwable ignored) {}
                if (tv instanceof View) setRoundOutline((View) tv, r);
            }
        } catch (Throwable ignored) {}
        try {
            Object cont = XposedHelpers.getObjectField(expObj, "mExpandedViewContainer");
            if (cont instanceof View) setRoundOutline((View) cont, r);
        } catch (Throwable ignored) {}
        setRoundOutline(root, r);
    }

    // ==================== HOOK ZALO (CO LAP RIENG ZALOBUBBLEACTIVITY) ====================

    private void hookZaloBubble(ClassLoader cl) {
        final Class<?> decorCls = XposedHelpers.findClassIfExists("com.android.internal.policy.DecorView", cl);

        // 1. Theo doi Activity de map DecorView -> Activity va chay nen top padding
        try {
            XC_MethodHook actTrackHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (!(p.thisObject instanceof Activity)) return;
                    final Activity act = (Activity) p.thisObject;
                    Window w = act.getWindow();
                    View decor = (w != null) ? w.peekDecorView() : null;
                    if (decor != null) {
                        zaloDecorToActivity.put(decor, new WeakReference<>(act));
                    }

                    if (!isActivityBubble(act)) return;

                    ensureZaloSettings(act);
                    if (loggedOnce.add("zact:" + act.getClass().getSimpleName())) {
                        XposedBridge.log(TAG + "Zalo Bubble Activity: " + act.getClass().getSimpleName());
                    }

                    if (decor != null) {
                        lastZaloBubbleDecor = new WeakReference<>(decor);
                        final View fDecor = decor;
                        fDecor.post(() -> {
                            fDecor.requestApplyInsets();
                            compactBubbleTopPadding(fDecor);
                            dumpZaloTopOnce(act, fDecor);
                        });
                    }
                }
            };
            XposedBridge.hookAllMethods(Activity.class, "onContentChanged", actTrackHook);
            XposedBridge.hookAllMethods(Activity.class, "onAttachedToWindow", actTrackHook);
            XposedBridge.hookAllMethods(Activity.class, "onResume", actTrackHook);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi track Activity Zalo: " + t.getMessage());
        }

        // 2. Hook DUNG lop khai bao dispatchApplyWindowInsets (cat statusBars + captionBar trong Bubble)
        if (decorCls != null) {
            try {
                Method dispatchMethod = findDeclaredMethodUp(decorCls, "dispatchApplyWindowInsets", WindowInsets.class);
                if (dispatchMethod != null) {
                    XposedBridge.log(TAG + "Zalo hook " + dispatchMethod.getDeclaringClass().getSimpleName() + ".dispatchApplyWindowInsets");
                    XposedBridge.hookMethod(dispatchMethod, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            if (!decorCls.isInstance(p.thisObject)) return;
                            if (p.args == null || p.args.length == 0 || !(p.args[0] instanceof WindowInsets)) return;

                            View decor = (View) p.thisObject;
                            Activity act = resolveActivityFromDecor(decor);
                            if (act == null || !isActivityBubble(act)) return;

                            ensureZaloSettings(act);
                            lastZaloBubbleDecor = new WeakReference<>(decor);

                            WindowInsets in = (WindowInsets) p.args[0];
                            Insets sb = in.getInsets(WindowInsets.Type.statusBars());
                            Insets cap = in.getInsets(WindowInsets.Type.captionBar());
                            Insets sbIgn = in.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars());
                            Insets capIgn = in.getInsetsIgnoringVisibility(WindowInsets.Type.captionBar());
                            @SuppressWarnings("deprecation")
                            int sysTop = in.getSystemWindowInsetTop();

                            String key = "z_in:" + sb.top + ":" + cap.top + ":" + sbIgn.top + ":" + capIgn.top + ":" + sysTop;
                            if (loggedOnce.add(key)) {
                                XposedBridge.log(TAG + "Zalo Insets: sb=" + sb.top + " cap=" + cap.top
                                        + " sbIgn=" + sbIgn.top + " capIgn=" + capIgn.top
                                        + " sys=" + sysTop + " -> target=" + cfgTopBarHeight);
                            }

                            if (cfgTopBarHeight < 0) return;

                            Insets tap = in.getInsets(WindowInsets.Type.tappableElement());
                            Insets gest = in.getInsets(WindowInsets.Type.mandatorySystemGestures());
                            Insets sysGest = in.getInsets(WindowInsets.Type.systemGestures());

                            if (sb.top > cfgTopBarHeight || cap.top > cfgTopBarHeight
                                    || sbIgn.top > cfgTopBarHeight || capIgn.top > cfgTopBarHeight
                                    || sysTop > cfgTopBarHeight) {
                                WindowInsets.Builder b = new WindowInsets.Builder(in);
                                b.setInsets(WindowInsets.Type.statusBars(), clampTop(sb, cfgTopBarHeight));
                                b.setInsets(WindowInsets.Type.captionBar(), clampTop(cap, cfgTopBarHeight));
                                b.setInsetsIgnoringVisibility(WindowInsets.Type.statusBars(), clampTop(sbIgn, cfgTopBarHeight));
                                b.setInsetsIgnoringVisibility(WindowInsets.Type.captionBar(), clampTop(capIgn, cfgTopBarHeight));
                                b.setInsets(WindowInsets.Type.tappableElement(), clampTop(tap, cfgTopBarHeight));
                                b.setInsets(WindowInsets.Type.mandatorySystemGestures(), clampTop(gest, cfgTopBarHeight));
                                b.setInsets(WindowInsets.Type.systemGestures(), clampTop(sysGest, cfgTopBarHeight));
                                p.args[0] = b.build();
                            }
                        }
                    });
                }
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Loi hook dispatchApplyWindowInsets Zalo: " + t.getMessage());
            }
        }

        // 3. Hook truc tiep com.zing.zalo.zview.actionbar.ActionBar (xu ly triet de khoang dem 144px cua Zalo)
        // Chi kich hoat khi ActionBar nam trong ZaloBubbleActivity (giu nguyen Zalo toan man hinh)
        try {
            Class<?> abCls = XposedHelpers.findClassIfExists("com.zing.zalo.zview.actionbar.ActionBar", cl);
            if (abCls != null) {
                XposedBridge.log(TAG + "Zalo hook ActionBar cho Bubble");

                XposedBridge.hookAllMethods(abCls, "onMeasure", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (cfgTopBarHeight < 0 || !(p.thisObject instanceof ViewGroup)) return;
                        ViewGroup ab = (ViewGroup) p.thisObject;
                        Activity act = resolveActivityFromView(ab);
                        if (act == null || !isActivityBubble(act)) return;

                        ensureZaloSettings(act);
                        lastZaloActionBar = new WeakReference<>(ab);

                        Integer origTop = zaloActionBarOrigTop.get(ab);
                        if (origTop != null && origTop > cfgTopBarHeight) {
                            int delta = origTop - cfgTopBarHeight;
                            int w = ab.getMeasuredWidth();
                            int h = ab.getMeasuredHeight();
                            if (h - delta >= 80) {
                                XposedHelpers.callMethod(ab, "setMeasuredDimension", w, h - delta);
                            }
                        }
                    }
                });

                XposedBridge.hookAllMethods(abCls, "onLayout", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (cfgTopBarHeight < 0 || !(p.thisObject instanceof ViewGroup)) return;
                        ViewGroup ab = (ViewGroup) p.thisObject;
                        Activity act = resolveActivityFromView(ab);
                        if (act == null || !isActivityBubble(act)) return;

                        ensureZaloSettings(act);
                        lastZaloActionBar = new WeakReference<>(ab);

                        int parentH = ab.getHeight();
                        if (parentH <= 80) return;

                        int minChildTop = Integer.MAX_VALUE;
                        for (int i = 0; i < ab.getChildCount(); i++) {
                            View c = ab.getChildAt(i);
                            if (c == null || c.getVisibility() != View.VISIBLE) continue;
                            int ch = c.getHeight();
                            if (ch <= 6 || ch >= parentH - 4) continue;
                            if (c.getTop() < minChildTop) minChildTop = c.getTop();
                        }

                        if (minChildTop == Integer.MAX_VALUE) return;

                        Integer storedOrig = zaloActionBarOrigTop.get(ab);
                        if (storedOrig == null) {
                            // Chi bat khi khoang trong tren dau ActionBar lon (>= 60px, tuc la dem status bar)
                            if (minChildTop >= 60 && minChildTop <= 220) {
                                zaloActionBarOrigTop.put(ab, minChildTop);
                                storedOrig = minChildTop;
                                if (loggedOnce.add("z_ab_shrink:" + minChildTop)) {
                                    XposedBridge.log(TAG + "Zalo ActionBar Bubble: phat hien dem tren "
                                            + minChildTop + "px -> nen xuong " + cfgTopBarHeight + "px");
                                }
                                ab.post(ab::requestLayout);
                            } else {
                                return;
                            }
                        }

                        int targetTop = Math.min(storedOrig, cfgTopBarHeight);
                        int shiftUp = minChildTop - targetTop;
                        if (shiftUp > 0) {
                            for (int i = 0; i < ab.getChildCount(); i++) {
                                View c = ab.getChildAt(i);
                                if (c == null || c.getVisibility() != View.VISIBLE) continue;
                                int ch = c.getHeight();
                                if (ch <= 6 || ch >= parentH - 4) continue;
                                c.offsetTopAndBottom(-shiftUp);
                            }
                        }
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi hook ActionBar Zalo: " + t.getMessage());
        }

        // 4. DecorCaptionView trong Zalo Bubble
        try {
            Class<?> capCls = XposedHelpers.findClassIfExists("com.android.internal.policy.DecorCaptionView", cl);
            if (capCls != null) {
                XposedBridge.hookAllMethods(capCls, "onMeasure", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof View) {
                            View v = (View) p.thisObject;
                            Activity act = resolveActivityFromView(v);
                            if (act == null || !isActivityBubble(act)) return;
                            ensureZaloSettings(act);
                            if (cfgTopBarHeight >= 0 && v.getMeasuredHeight() > cfgTopBarHeight) {
                                XposedHelpers.callMethod(v, "setMeasuredDimension", v.getMeasuredWidth(), cfgTopBarHeight);
                            }
                        }
                    }
                });
            }
        } catch (Throwable ignored) {}
    }

    // Du phong: Neu ZaloBubbleActivity dung paddingTop hoac spacer view status_bar thay vi ActionBar
    private void compactBubbleTopPadding(View decor) {
        if (decor == null || cfgTopBarHeight < 0) return;
        try {
            View content = decor.findViewById(android.R.id.content);
            if (!(content instanceof ViewGroup)) return;
            int[] dLoc = new int[2];
            decor.getLocationOnScreen(dLoc);
            compactTopWalk((ViewGroup) content, dLoc[1], 0);
        } catch (Throwable ignored) {}
    }

    private void compactTopWalk(ViewGroup parent, int decorLocY, int depth) {
        if (depth > 4) return;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View c = parent.getChildAt(i);
            if (c == null || c.getVisibility() != View.VISIBLE) continue;

            int[] loc = new int[2];
            c.getLocationOnScreen(loc);
            int relY = loc[1] - decorLocY;

            if (relY <= 8) {
                int padT = c.getPaddingTop();
                Integer origPad = zaloPaddedViewOrigTop.get(c);
                if (origPad == null && padT >= 60 && padT <= 220) {
                    zaloPaddedViewOrigTop.put(c, padT);
                    origPad = padT;
                }
                if (origPad != null) {
                    int targetPad = Math.min(origPad, cfgTopBarHeight);
                    if (c.getPaddingTop() != targetPad) {
                        c.setPadding(c.getPaddingLeft(), targetPad, c.getPaddingRight(), c.getPaddingBottom());
                        if (loggedOnce.add("z_pad:" + c.getClass().getSimpleName() + ":" + origPad)) {
                            XposedBridge.log(TAG + "Zalo Bubble padT: " + c.getClass().getSimpleName()
                                    + " (" + getResNameSafe(c) + ") " + origPad + " -> " + targetPad);
                        }
                    }
                }

                if (!(c instanceof ViewGroup)) {
                    String resName = getResNameSafe(c).toLowerCase();
                    if ((resName.contains("status_bar") || resName.contains("statusbar") || resName.contains("caption"))
                            && c.getHeight() >= 60 && c.getHeight() <= 220) {
                        ViewGroup.LayoutParams lp = c.getLayoutParams();
                        if (lp != null && lp.height != cfgTopBarHeight) {
                            lp.height = cfgTopBarHeight;
                            c.setLayoutParams(lp);
                            if (loggedOnce.add("z_spacer:" + resName)) {
                                XposedBridge.log(TAG + "Zalo Bubble spacer: " + resName + " -> " + cfgTopBarHeight);
                            }
                        }
                    }
                }
            }

            if (c instanceof ViewGroup) {
                compactTopWalk((ViewGroup) c, decorLocY, depth + 1);
            }
        }
    }

    private void dumpZaloTopOnce(Activity act, View decor) {
        if (decor.getHeight() <= 0 || !loggedOnce.add("z_dump:" + act.getClass().getSimpleName())) return;
        try {
            int[] dLoc = new int[2];
            decor.getLocationOnScreen(dLoc);
            View content = decor.findViewById(android.R.id.content);
            if (!(content instanceof ViewGroup)) return;
            int[] count = new int[]{0};
            dumpTopViews((ViewGroup) content, dLoc[1], 0, count);
        } catch (Throwable ignored) {}
    }

    private void dumpTopViews(ViewGroup parent, int decorLocY, int depth, int[] count) {
        if (depth > 3 || count[0] >= 8) return;
        for (int i = 0; i < parent.getChildCount() && count[0] < 8; i++) {
            View c = parent.getChildAt(i);
            if (c == null || c.getVisibility() != View.VISIBLE) continue;
            int[] loc = new int[2];
            c.getLocationOnScreen(loc);
            int relY = loc[1] - decorLocY;
            if (relY < 260 && (c.getPaddingTop() > 0 || (c.getHeight() > 10 && c.getHeight() < 320))) {
                XposedBridge.log(TAG + "ZView[d=" + depth + ",i=" + i + "]: " + c.getClass().getSimpleName()
                        + " id=" + getResNameSafe(c) + " relY=" + relY + " h=" + c.getHeight()
                        + " padT=" + c.getPaddingTop());
                count[0]++;
            }
            if (c instanceof ViewGroup) dumpTopViews((ViewGroup) c, decorLocY, depth + 1, count);
        }
    }

    private Method findDeclaredMethodUp(Class<?> cls, String name, Class<?>... params) {
        Class<?> cur = cls;
        while (cur != null) {
            try {
                return cur.getDeclaredMethod(name, params);
            } catch (NoSuchMethodException ignored) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }

    private String getResNameSafe(View v) {
        try {
            int id = v.getId();
            if (id != View.NO_ID && id != 0) return v.getResources().getResourceEntryName(id);
        } catch (Throwable ignored) {}
        return "";
    }

    private Activity resolveActivityFromView(View v) {
        if (v == null) return null;
        Activity a = unwrapActivity(v.getContext());
        if (a != null) return a;
        return resolveActivityFromDecor(v.getRootView());
    }

    private Activity resolveActivityFromDecor(View decor) {
        if (decor == null) return null;
        WeakReference<Activity> ref = zaloDecorToActivity.get(decor);
        if (ref != null) {
            Activity a = ref.get();
            if (a != null) return a;
        }
        try {
            Object wObj = XposedHelpers.getObjectField(decor, "mWindow");
            if (wObj instanceof Window) {
                Activity a = unwrapActivity(((Window) wObj).getContext());
                if (a != null) {
                    zaloDecorToActivity.put(decor, new WeakReference<>(a));
                    return a;
                }
            }
        } catch (Throwable ignored) {}
        return unwrapActivity(decor.getContext());
    }

    private Insets clampTop(Insets ins, int maxTop) {
        if (ins == null) return Insets.NONE;
        return Insets.of(ins.left, Math.min(ins.top, maxTop), ins.right, ins.bottom);
    }

    private Activity unwrapActivity(Context ctx) {
        int guard = 0;
        while (ctx instanceof ContextWrapper && guard++ < 10) {
            if (ctx instanceof Activity) return (Activity) ctx;
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        return (ctx instanceof Activity) ? (Activity) ctx : null;
    }

    private boolean isActivityBubble(Activity act) {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                return act.isLaunchedFromBubble();
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void setRoundOutline(View view, float radius) {
        try {
            view.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline out) {
                    if (v.getWidth() > 0 && v.getHeight() > 0) {
                        out.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
                    }
                }
            });
            view.setClipToOutline(true);
        } catch (Throwable ignored) {}
    }

    private int getScreenH() {
        DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
        return Math.max(dm.widthPixels, dm.heightPixels);
    }

    private int getStatusBarH() {
        try {
            int id = Resources.getSystem().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) return Resources.getSystem().getDimensionPixelSize(id);
        } catch (Throwable ignored) {}
        return 144;
    }
}
