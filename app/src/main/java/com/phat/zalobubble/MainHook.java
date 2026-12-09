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

    // Thong so doc tu Settings.System (chinh bang script zb_config.sh trong MT Manager)
    private static volatile int cfgTopMargin = 8;        // zb_top_margin
    private static volatile int cfgGap = 10;             // zb_gap
    private static volatile int cfgBottomMargin = 65;    // zb_bottom_margin
    private static volatile float cfgIconRadius = 42f;   // zb_icon_radius
    private static volatile float cfgFrameRadius = 115f; // zb_frame_radius
    private static volatile int cfgTopBarHeight = 32;    // zb_top_bar
    private static volatile int cfgSidePadding = 16;     // zb_side_padding

    private static volatile boolean sysSettingsInit = false;
    private static volatile boolean zaloSettingsInit = false;
    private static volatile int lastBubbleRowHeight = 132;
    private static volatile int lastExpandedY = 260;

    // Co lap chat che trong SystemUI: Chi ap dung cho doi tuong cua Bubble
    private static final Map<Object, Boolean> bubbleTaskViews =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> bubbleTaskControllers =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> bubbleSurfaceControls =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> bubbleTaskTokens =
            Collections.synchronizedMap(new WeakHashMap<>());

    // Anh xa DecorView -> Activity trong Zalo (fix loi DecorContext khong wrap Activity)
    private static final Map<View, WeakReference<Activity>> zaloDecorToActivity =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile WeakReference<View> lastZaloBubbleDecor = new WeakReference<>(null);
    private static final Set<String> loggedOnce = Collections.newSetFromMap(new ConcurrentHashMap<>());

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (PKG_SYSTEMUI.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "v4.8: Nap thanh cong vao SystemUI (chi ap dung cho Bubble)");
            hookSystemUI(lpparam.classLoader);
        } else if (PKG_ZALO.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "v4.8: Nap thanh cong vao Zalo");
            hookZaloBubbleInsets(lpparam.classLoader);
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
                                readAllKeys(cr, false);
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

    private void readAllKeys(ContentResolver cr, boolean forceLog) {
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
                XposedBridge.log(TAG + "v4.8 Config: top=" + cfgTopMargin + ", gap=" + cfgGap
                        + ", topBar=" + cfgTopBarHeight + ", bot=" + cfgBottomMargin
                        + ", iconR=" + (int) cfgIconRadius + ", frameR=" + (int) cfgFrameRadius);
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
                                        View decor = lastZaloBubbleDecor.get();
                                        if (decor != null) decor.post(decor::requestApplyInsets);
                                    }
                                } catch (Throwable ignored) {}
                            }
                        });
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Loi Settings Zalo: " + t.getMessage());
            }
        }
    }

    // ==================== DANG KY DOI TUONG RIENG CUA BUBBLE ====================

    private void registerBubbleTaskObjects(Object expObj) {
        if (expObj == null) return;
        try {
            Object tv = XposedHelpers.getObjectField(expObj, "mTaskView");
            if (tv != null) {
                registerTaskView(tv);
            }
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
        boolean hasLeash = false;
        boolean hasToken = false;
        if (ctrl != null) {
            bubbleTaskControllers.put(ctrl, Boolean.TRUE);
            hasLeash = extractLeash(ctrl);
            hasToken = extractToken(ctrl);
        }
        if (loggedOnce.add("reg_tv:" + (ctrl != null) + ":" + hasLeash + ":" + hasToken)) {
            XposedBridge.log(TAG + "BubbleTaskView reg: ctrl=" + (ctrl != null)
                    + " leash=" + hasLeash + " token=" + hasToken);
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

    private boolean extractLeash(Object ctrl) {
        if (ctrl == null) return false;
        boolean ok = false;
        try {
            Object leash = XposedHelpers.getObjectField(ctrl, "mTaskLeash");
            if (leash != null) { bubbleSurfaceControls.put(leash, Boolean.TRUE); ok = true; }
        } catch (Throwable ignored) {}
        return ok;
    }

    private boolean extractToken(Object ctrl) {
        if (ctrl == null) return false;
        boolean ok = false;
        try {
            Object token = XposedHelpers.getObjectField(ctrl, "mTaskToken");
            if (token != null) { bubbleTaskTokens.put(token, Boolean.TRUE); ok = true; }
        } catch (Throwable ignored) {}
        try {
            Object taskInfo = XposedHelpers.getObjectField(ctrl, "mTaskInfo");
            if (taskInfo != null) {
                Object token = XposedHelpers.getObjectField(taskInfo, "token");
                if (token != null) { bubbleTaskTokens.put(token, Boolean.TRUE); ok = true; }
            }
        } catch (Throwable ignored) {}
        return ok;
    }

    private int computeTargetIconTop() {
        return getStatusBarH() + cfgTopMargin;
    }

    private int computeTargetChatTop() {
        return computeTargetIconTop() + lastBubbleRowHeight + cfgGap;
    }

    // ==================== HOOK SYSTEMUI (CHI BUBBLE) ====================

    private void hookSystemUI(ClassLoader cl) {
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
                        lastExpandedY = targetY;
                        Object r = p.getResult();
                        if (r instanceof Float) p.setResult((float) targetY);
                        else if (r instanceof Integer) p.setResult(targetY);
                    }
                });

                XC_MethodHook hHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        int maxH = Math.max(800, getScreenH() - lastExpandedY - cfgBottomMargin);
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

        try {
            Class<?> stackCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BubbleStackView", cl);
            if (stackCls != null) {
                XC_MethodHook sHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof ViewGroup) {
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

        try {
            Class<?> iconCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BadgedImageView", cl);
            if (iconCls != null) {
                XC_MethodHook iHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof View) {
                            View v = (View) p.thisObject;
                            ensureSystemSettings(v.getContext());
                            if (v.getHeight() > 60 && v.getHeight() < 260) {
                                lastBubbleRowHeight = v.getHeight();
                            }
                            roundIconDeep(v, 0);
                        }
                    }
                };
                XposedBridge.hookAllMethods(iconCls, "onFinishInflate", iHook);
                XposedBridge.hookAllMethods(iconCls, "onSizeChanged", iHook);
                XposedBridge.hookAllMethods(iconCls, "onLayout", iHook);
                XposedBridge.hookAllMethods(iconCls, "setRenderedBubble", iHook);

                XC_MethodHook clipHook = new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (cfgIconRadius > 0f && p.thisObject instanceof View
                                && p.args != null && p.args.length > 0 && p.args[0] instanceof Canvas) {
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
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        Object sc = p.getObjectExtra("sc");
                        if (sc instanceof Integer && p.args != null && p.args.length > 0 && p.args[0] instanceof Canvas) {
                            ((Canvas) p.args[0]).restoreToCount((Integer) sc);
                        }
                    }
                };
                XposedBridge.hookAllMethods(iconCls, "draw", clipHook);
                XposedBridge.hookAllMethods(iconCls, "onDraw", clipHook);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi BadgedIcon: " + t.getMessage());
        }

        try {
            Class<?> expCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BubbleExpandedView", cl);
            if (expCls != null) {
                XC_MethodHook fHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof ViewGroup) {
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

        hookIsolatedBubbleTaskSurface(cl);
    }

    private void hookIsolatedBubbleTaskSurface(ClassLoader cl) {
        try {
            Class<?> tvCls = XposedHelpers.findClassIfExists("com.android.wm.shell.taskview.TaskView", cl);
            if (tvCls != null) {
                XposedBridge.hookAllMethods(tvCls, "setCornerRadius", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (cfgFrameRadius > 0f && isBubbleTaskView(p.thisObject)
                                && p.args != null && p.args.length > 0 && p.args[0] instanceof Float) {
                            float oldR = (Float) p.args[0];
                            if (oldR > 0f && oldR < cfgFrameRadius) p.args[0] = cfgFrameRadius;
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
                XposedBridge.hookAllMethods(ctrlCls, "onTaskAppeared", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (bubbleTaskControllers.containsKey(p.thisObject)) {
                            extractLeash(p.thisObject);
                            extractToken(p.thisObject);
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

        try {
            Class<?> scTx = XposedHelpers.findClassIfExists("android.view.SurfaceControl$Transaction", cl);
            if (scTx != null) {
                XposedBridge.hookAllMethods(scTx, "setCornerRadius", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (cfgFrameRadius > 0f && p.args != null && p.args.length >= 2
                                && p.args[0] != null && p.args[1] instanceof Float
                                && bubbleSurfaceControls.containsKey(p.args[0])) {
                            float oldR = (Float) p.args[1];
                            if (oldR > 0f && oldR < cfgFrameRadius) p.args[1] = cfgFrameRadius;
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
                if (vg.getHeight() > 60 && vg.getHeight() < 260) {
                    lastBubbleRowHeight = vg.getHeight();
                }
                if (exp) {
                    int curTop = vg.getTop();
                    if (curTop > 0) {
                        vg.setTranslationY(computeTargetIconTop() - curTop);
                    }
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

        if (cfgFrameRadius <= 0f) return;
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

    // ==================== HOOK ZALO (FIX DECORCONTEXT -> ACTIVITY) ====================

    private void hookZaloBubbleInsets(ClassLoader cl) {
        // 1. Gan DecorView -> Activity truc tiep tu vong doi Activity (tranh loi DecorContext)
        try {
            XC_MethodHook actTrackHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (p.thisObject instanceof Activity) {
                        Activity act = (Activity) p.thisObject;
                        Window w = act.getWindow();
                        if (w != null) {
                            View decor = w.peekDecorView();
                            if (decor == null) {
                                try { decor = w.getDecorView(); } catch (Throwable ignored) {}
                            }
                            if (decor != null) {
                                zaloDecorToActivity.put(decor, new WeakReference<>(act));
                            }
                        }
                        boolean isBubble = isActivityBubble(act);
                        boolean isMulti = act.isInMultiWindowMode();
                        if (isBubble || isMulti) {
                            ensureZaloSettings(act);
                            if (loggedOnce.add("zact:" + act.getClass().getSimpleName() + ":" + isBubble + ":" + isMulti)) {
                                XposedBridge.log(TAG + "Zalo Activity [" + act.getClass().getSimpleName()
                                        + "] bubble=" + isBubble + " multi=" + isMulti);
                            }
                        }
                    }
                }
            };
            XposedBridge.hookAllMethods(Activity.class, "onAttachedToWindow", actTrackHook);
            XposedBridge.hookAllMethods(Activity.class, "onResume", actTrackHook);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi track Activity Zalo: " + t.getMessage());
        }

        // 2. Hook DecorView.dispatchApplyWindowInsets: Lay dung Activity qua map hoac mWindow
        try {
            Class<?> decorCls = XposedHelpers.findClassIfExists("com.android.internal.policy.DecorView", cl);
            if (decorCls != null) {
                XposedBridge.hookAllMethods(decorCls, "dispatchApplyWindowInsets", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (!(p.thisObject instanceof View) || p.args == null || p.args.length == 0
                                || !(p.args[0] instanceof WindowInsets)) {
                            return;
                        }
                        View decor = (View) p.thisObject;
                        Activity act = resolveActivityFromDecor(decor);
                        if (act == null) return;

                        boolean isBubble = isActivityBubble(act);
                        boolean isMulti = act.isInMultiWindowMode();
                        WindowInsets in = (WindowInsets) p.args[0];

                        Insets sb = in.getInsets(WindowInsets.Type.statusBars());
                        Insets cap = in.getInsets(WindowInsets.Type.captionBar());
                        @SuppressWarnings("deprecation")
                        int sysTop = in.getSystemWindowInsetTop();

                        if (isBubble || isMulti) {
                            ensureZaloSettings(act);
                            String key = "zalo_in:" + act.getClass().getSimpleName()
                                    + ":" + isBubble + ":" + isMulti
                                    + ":" + sb.top + ":" + cap.top + ":" + sysTop;
                            if (loggedOnce.add(key)) {
                                XposedBridge.log(TAG + "Zalo Insets [" + act.getClass().getSimpleName()
                                        + "] bubble=" + isBubble + " multi=" + isMulti
                                        + " sbTop=" + sb.top + " capTop=" + cap.top
                                        + " sysTop=" + sysTop + " -> target=" + cfgTopBarHeight);
                            }
                        }

                        // Chi ep khi dung la Bubble (giu nguyen Zalo toan man hinh & cua so noi thuong)
                        if (!isBubble || cfgTopBarHeight < 0) return;

                        lastZaloBubbleDecor = new WeakReference<>(decor);
                        Insets sbIgn = in.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars());
                        Insets capIgn = in.getInsetsIgnoringVisibility(WindowInsets.Type.captionBar());
                        Insets tap = in.getInsets(WindowInsets.Type.tappableElement());
                        Insets gest = in.getInsets(WindowInsets.Type.mandatorySystemGestures());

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
                            p.args[0] = b.build();
                            if (loggedOnce.add("zalo_clamp:" + act.getClass().getSimpleName() + ":" + cfgTopBarHeight)) {
                                XposedBridge.log(TAG + "Da ep mong top inset Zalo Bubble xuong " + cfgTopBarHeight + "px");
                            }
                        }
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi hook DecorView Zalo: " + t.getMessage());
        }

        // 3. DecorCaptionView trong Zalo Bubble
        try {
            Class<?> capCls = XposedHelpers.findClassIfExists("com.android.internal.policy.DecorCaptionView", cl);
            if (capCls != null) {
                XposedBridge.hookAllMethods(capCls, "onMeasure", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof View) {
                            View v = (View) p.thisObject;
                            Activity act = resolveActivityFromDecor(v.getRootView());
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

    private Activity resolveActivityFromDecor(View decor) {
        if (decor == null) return null;
        WeakReference<Activity> ref = zaloDecorToActivity.get(decor);
        if (ref != null) {
            Activity a = ref.get();
            if (a != null) return a;
        }
        // Du phong 1: Lay Window.getContext() tu truong mWindow cua DecorView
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
        // Du phong 2: Thu unwrap truc tiep context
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
        return 110;
    }
}
