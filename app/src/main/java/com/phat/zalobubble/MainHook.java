package com.phat.zalobubble;

import android.content.res.Resources;
import android.graphics.Outline;
import android.graphics.PointF;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    private static final String TAG = "[ZaloBubbleMod] ";
    private static final String PKG_SYSTEMUI = "com.android.systemui";
    private static final String CONF_PATH = "/data/local/tmp/zalobubble.conf";

    private static volatile boolean cfgDebug = true;
    private static volatile int cfgShiftUpY = 100;
    private static volatile int cfgBottomMargin = 90;
    private static volatile float cfgIconRadius = 36f;
    private static volatile float cfgFrameRadius = 72f;
    private static volatile boolean cfgShrinkTopBar = true;
    private static volatile int cfgTopBarHeight = 48;
    private static volatile int cfgSidePadding = 18;

    private static volatile long lastConfCheck = 0L;
    private static volatile long lastConfMod = -1L;
    private static volatile int lastExpandedY = 240;
    private static volatile boolean dumpedViewTree = false;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (PKG_SYSTEMUI.equals(lpparam.packageName)) {
            reloadConfigIfNeeded(true);
            hookSystemUIBubbles(lpparam);
        }
    }

    private void reloadConfigIfNeeded(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && (now - lastConfCheck < 1500L)) return;
        lastConfCheck = now;

        File f = new File(CONF_PATH);
        if (!f.exists() || !f.canRead()) return;

        long mod = f.lastModified();
        if (!force && mod == lastConfMod) return;
        lastConfMod = mod;

        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String k = line.substring(0, eq).trim().toLowerCase();
                String v = line.substring(eq + 1).trim();
                switch (k) {
                    case "debug": cfgDebug = parseInt(v, 1) != 0; break;
                    case "shift_up_y": cfgShiftUpY = parseInt(v, cfgShiftUpY); break;
                    case "bottom_margin": cfgBottomMargin = parseInt(v, cfgBottomMargin); break;
                    case "icon_radius": cfgIconRadius = parseFloat(v, cfgIconRadius); break;
                    case "frame_radius": cfgFrameRadius = parseFloat(v, cfgFrameRadius); break;
                    case "shrink_top_bar": cfgShrinkTopBar = parseInt(v, 1) != 0; break;
                    case "top_bar_height": cfgTopBarHeight = parseInt(v, cfgTopBarHeight); break;
                    case "side_padding": cfgSidePadding = parseInt(v, cfgSidePadding); break;
                }
            }
            log("Da nap conf: shiftY=" + cfgShiftUpY + ", bottom=" + cfgBottomMargin
                    + ", iconR=" + cfgIconRadius + ", frameR=" + cfgFrameRadius
                    + ", topBar=" + cfgTopBarHeight + ", pad=" + cfgSidePadding);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi doc conf: " + t.getMessage());
        }
    }

    private void hookSystemUIBubbles(XC_LoadPackage.LoadPackageParam lpparam) {
        ClassLoader cl = lpparam.classLoader;

        try {
            Class<?> positionerClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.bubbles.BubblePositioner", cl);

            if (positionerClass != null) {
                XposedBridge.hookAllMethods(positionerClass, "getExpandedBubbleXY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        reloadConfigIfNeeded(false);
                        if (cfgShiftUpY <= 0) return;
                        Object res = param.getResult();
                        if (res instanceof PointF) {
                            PointF pt = (PointF) res;
                            float minTop = getStatusBarHeightPx() + 8f;
                            pt.y = Math.max(minTop, pt.y - cfgShiftUpY);
                        }
                    }
                });

                XposedBridge.hookAllMethods(positionerClass, "getExpandedViewY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        reloadConfigIfNeeded(false);
                        int minSafeY = getStatusBarHeightPx() + 140;
                        Object res = param.getResult();
                        if (res instanceof Float) {
                            float target = cfgShiftUpY > 0 ? Math.max(minSafeY, (Float) res - cfgShiftUpY) : (Float) res;
                            lastExpandedY = (int) target;
                            param.setResult(target);
                        } else if (res instanceof Integer) {
                            int target = cfgShiftUpY > 0 ? Math.max(minSafeY, (Integer) res - cfgShiftUpY) : (Integer) res;
                            lastExpandedY = target;
                            param.setResult(target);
                        }
                    }
                });

                XC_MethodHook heightClampHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        reloadConfigIfNeeded(false);
                        int safeMax = getScreenHeightPx() - lastExpandedY - cfgBottomMargin;
                        if (safeMax < 800) safeMax = 800;
                        Object res = param.getResult();
                        if (res instanceof Float) param.setResult((float) safeMax);
                        else if (res instanceof Integer) param.setResult(safeMax);
                    }
                };
                XposedBridge.hookAllMethods(positionerClass, "getExpandedViewHeight", heightClampHook);
                XposedBridge.hookAllMethods(positionerClass, "getMaxExpandedViewHeight", heightClampHook);

                XposedBridge.hookAllMethods(positionerClass, "getExpandedViewContainerPadding", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        reloadConfigIfNeeded(false);
                        if (cfgSidePadding < 0) return;
                        Object res = param.getResult();
                        if (res instanceof int[]) {
                            int[] pad = (int[]) res;
                            if (pad.length >= 4) {
                                pad[0] = cfgSidePadding;
                                pad[2] = cfgSidePadding;
                                param.setResult(pad);
                            }
                        }
                    }
                });
                log("v3-conf: Da hook BubblePositioner");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi BubblePositioner: " + t.getMessage());
        }

        try {
            Class<?> badgedIconClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.bubbles.BadgedImageView", cl);
            if (badgedIconClass != null) {
                XC_MethodHook iconRoundHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        reloadConfigIfNeeded(false);
                        if (cfgIconRadius >= 0f && param.thisObject instanceof View) {
                            applyRoundedOutline((View) param.thisObject, cfgIconRadius);
                        }
                    }
                };
                XposedBridge.hookAllMethods(badgedIconClass, "onFinishInflate", iconRoundHook);
                XposedBridge.hookAllMethods(badgedIconClass, "onSizeChanged", iconRoundHook);
                XposedBridge.hookAllMethods(badgedIconClass, "setRenderedBubble", iconRoundHook);
                log("v3-conf: Da hook BadgedImageView");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi BadgedImageView: " + t.getMessage());
        }

        try {
            Class<?> expandedViewClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.bubbles.BubbleExpandedView", cl);
            if (expandedViewClass != null) {
                XC_MethodHook styleHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        reloadConfigIfNeeded(false);
                        if (param.thisObject instanceof ViewGroup) {
                            final ViewGroup root = (ViewGroup) param.thisObject;
                            applyExpandedViewStyling(param.thisObject, root);
                            root.post(() -> applyExpandedViewStyling(param.thisObject, root));
                        }
                    }
                };
                XposedBridge.hookAllMethods(expandedViewClass, "onFinishInflate", styleHook);
                XposedBridge.hookAllMethods(expandedViewClass, "applyThemeAttrs", styleHook);
                XposedBridge.hookAllMethods(expandedViewClass, "updateHeight", styleHook);
                log("v3-conf: Da hook BubbleExpandedView");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi BubbleExpandedView: " + t.getMessage());
        }
    }

    private void applyExpandedViewStyling(Object expandedViewObj, ViewGroup root) {
        if (cfgFrameRadius >= 0f) {
            float r = cfgFrameRadius;
            try { XposedHelpers.setFloatField(expandedViewObj, "mCornerRadius", r); } catch (Throwable ignored) {}
            try {
                Object taskView = XposedHelpers.getObjectField(expandedViewObj, "mTaskView");
                if (taskView != null) {
                    try { XposedHelpers.callMethod(taskView, "setCornerRadius", r); } catch (Throwable ignored) {}
                    if (taskView instanceof View) applyRoundedOutline((View) taskView, r);
                }
            } catch (Throwable ignored) {}
            try {
                Object container = XposedHelpers.getObjectField(expandedViewObj, "mExpandedViewContainer");
                if (container instanceof View) applyRoundedOutline((View) container, r);
            } catch (Throwable ignored) {}
            applyRoundedOutline(root, r);
        }

        if (!dumpedViewTree && root.getChildCount() > 0 && root.getHeight() > 0) {
            dumpedViewTree = true;
            dumpChildren(root, 0);
        }

        if (cfgShrinkTopBar) {
            shrinkHeaderCandidates(root, 0);
        }
    }

    private void dumpChildren(ViewGroup parent, int depth) {
        if (depth > 2) return;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View c = parent.getChildAt(i);
            if (c == null) continue;
            ViewGroup.LayoutParams lp = c.getLayoutParams();
            int lpH = (lp != null) ? lp.height : -99;
            log("VIEW[d=" + depth + ",i=" + i + "]: " + c.getClass().getSimpleName()
                    + " id=" + getResNameSafe(c) + " h=" + c.getHeight() + " lpH=" + lpH);
            if (c instanceof ViewGroup) dumpChildren((ViewGroup) c, depth + 1);
        }
    }

    private void shrinkHeaderCandidates(ViewGroup parent, int depth) {
        if (depth > 2) return;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child == null) continue;
            String clsName = child.getClass().getSimpleName();
            if (clsName.contains("TaskView") || clsName.contains("SurfaceView")) continue;

            String resName = getResNameSafe(child);
            int actualH = child.getHeight();
            ViewGroup.LayoutParams lp = child.getLayoutParams();

            boolean nameMatch = resName.contains("handle") || resName.contains("caption")
                    || resName.contains("header") || resName.contains("top")
                    || resName.contains("bar") || resName.contains("drag")
                    || resName.contains("manage") || resName.contains("dot")
                    || clsName.toLowerCase().contains("caption") || clsName.toLowerCase().contains("handle");

            boolean topPosMatch = (depth <= 1 && i == 0 && actualH > cfgTopBarHeight && actualH < 260);

            if ((nameMatch || topPosMatch) && lp != null && actualH > cfgTopBarHeight) {
                if (lp.height != cfgTopBarHeight) {
                    log("Thu mong vien tren: " + clsName + " (" + resName + ") " + actualH + "px -> " + cfgTopBarHeight + "px");
                    lp.height = cfgTopBarHeight;
                    child.setLayoutParams(lp);
                    child.setMinimumHeight(cfgTopBarHeight);
                    child.setPadding(child.getPaddingLeft(), 2, child.getPaddingRight(), 2);
                    child.requestLayout();
                }
            }
            if (child instanceof ViewGroup) shrinkHeaderCandidates((ViewGroup) child, depth + 1);
        }
    }

    private void applyRoundedOutline(View view, final float radius) {
        try {
            view.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline outline) {
                    if (v.getWidth() > 0 && v.getHeight() > 0) {
                        outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
                    }
                }
            });
            view.setClipToOutline(true);
        } catch (Throwable ignored) {}
    }

    private String getResNameSafe(View v) {
        try {
            int id = v.getId();
            if (id != View.NO_ID && id != 0) return v.getResources().getResourceEntryName(id).toLowerCase();
        } catch (Throwable ignored) {}
        return "";
    }

    private int getScreenHeightPx() {
        DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
        return Math.max(dm.widthPixels, dm.heightPixels);
    }

    private int getStatusBarHeightPx() {
        try {
            Resources res = Resources.getSystem();
            int id = res.getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) return res.getDimensionPixelSize(id);
        } catch (Throwable ignored) {}
        return 110;
    }

    private int parseInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (Throwable e) { return def; }
    }

    private float parseFloat(String s, float def) {
        try { return Float.parseFloat(s); } catch (Throwable e) { return def; }
    }

    private void log(String msg) {
        if (cfgDebug) XposedBridge.log(TAG + msg);
    }
}
