package com.phat.zalobubble;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.SurfaceControlViewHost;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    private static final String TAG = "[ZaloBubbleMod] ";
    private static volatile int cfgShiftUpY = 125;
    private static volatile int cfgBottomMargin = 85;
    private static volatile float cfgIconRadius = 48f;
    private static volatile float cfgFrameRadius = 115f;
    private static volatile int cfgTopBarHeight = 28;
    private static volatile int cfgSidePadding = 16;
    private static volatile boolean settingsInit = false;
    private static volatile int lastExpandedY = 215;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if ("com.android.systemui".equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "v4.2: Nap thanh cong vao SystemUI");
            hookSystemUI(lpparam.classLoader);
        } else if ("com.zing.zalo".equals(lpparam.packageName)) {
            hookZaloCaption(lpparam.classLoader);
        }
    }

    private void ensureSettings(Context rawCtx) {
        if (rawCtx == null || settingsInit) return;
        Context ctx = rawCtx.getApplicationContext() != null ? rawCtx.getApplicationContext() : rawCtx;
        synchronized (MainHook.class) {
            if (settingsInit) return;
            settingsInit = true;
            try {
                ContentResolver cr = ctx.getContentResolver();
                initKey(cr, "zb_shift_y", cfgShiftUpY);
                initKey(cr, "zb_bottom_margin", cfgBottomMargin);
                initKey(cr, "zb_icon_radius", (int) cfgIconRadius);
                initKey(cr, "zb_frame_radius", (int) cfgFrameRadius);
                initKey(cr, "zb_top_bar", cfgTopBarHeight);
                initKey(cr, "zb_side_padding", cfgSidePadding);
                readKeys(cr);
                cr.registerContentObserver(Settings.System.CONTENT_URI, true,
                        new ContentObserver(new Handler(Looper.getMainLooper())) {
                            @Override
                            public void onChange(boolean selfChange, Uri uri) { readKeys(cr); }
                        });
                XposedBridge.log(TAG + "v4.2: Da ket noi SetEdit");
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Loi Settings: " + t.getMessage());
            }
        }
    }

    private void initKey(ContentResolver cr, String k, int def) {
        try { if (Settings.System.getString(cr, k) == null) Settings.System.putInt(cr, k, def); } catch (Throwable ignored) {}
    }

    private void readKeys(ContentResolver cr) {
        try {
            cfgShiftUpY = Settings.System.getInt(cr, "zb_shift_y", cfgShiftUpY);
            cfgBottomMargin = Settings.System.getInt(cr, "zb_bottom_margin", cfgBottomMargin);
            cfgIconRadius = Settings.System.getInt(cr, "zb_icon_radius", (int) cfgIconRadius);
            cfgFrameRadius = Settings.System.getInt(cr, "zb_frame_radius", (int) cfgFrameRadius);
            cfgTopBarHeight = Settings.System.getInt(cr, "zb_top_bar", cfgTopBarHeight);
            cfgSidePadding = Settings.System.getInt(cr, "zb_side_padding", cfgSidePadding);
        } catch (Throwable ignored) {}
    }

    private void hookSystemUI(ClassLoader cl) {
        try {
            Class<?> posCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BubblePositioner", cl);
            if (posCls != null) {
                XposedBridge.hookAllMethods(posCls, "getExpandedBubbleXY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (cfgShiftUpY > 0 && p.getResult() instanceof PointF) {
                            PointF pt = (PointF) p.getResult();
                            pt.y = Math.max(getStatusBarH() + 8f, pt.y - cfgShiftUpY);
                        }
                    }
                });
                XposedBridge.hookAllMethods(posCls, "getExpandedViewY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        int minY = getStatusBarH() + 130;
                        Object r = p.getResult();
                        if (r instanceof Float) {
                            float t = cfgShiftUpY > 0 ? Math.max(minY, (Float) r - cfgShiftUpY) : (Float) r;
                            lastExpandedY = (int) t;
                            p.setResult(t);
                        } else if (r instanceof Integer) {
                            int t = cfgShiftUpY > 0 ? Math.max(minY, (Integer) r - cfgShiftUpY) : (Integer) r;
                            lastExpandedY = t;
                            p.setResult(t);
                        }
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
                        if (cfgSidePadding >= 0 && p.getResult() instanceof int[]) {
                            int[] pad = (int[]) p.getResult();
                            if (pad.length >= 4) { pad[0] = cfgSidePadding; pad[2] = cfgSidePadding; p.setResult(pad); }
                        }
                    }
                });
            }
        } catch (Throwable t) { XposedBridge.log(TAG + "Loi Positioner: " + t.getMessage()); }

        try {
            Class<?> stackCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BubbleStackView", cl);
            if (stackCls != null) {
                XC_MethodHook sHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof ViewGroup) {
                            ensureSettings(((ViewGroup) p.thisObject).getContext());
                            styleStack(p.thisObject);
                        }
                    }
                };
                XposedBridge.hookAllMethods(stackCls, "showExpandedView", sHook);
                XposedBridge.hookAllMethods(stackCls, "updateExpandedBubble", sHook);
                XposedBridge.hookAllMethods(stackCls, "setExpanded", sHook);
                XposedBridge.hookAllMethods(stackCls, "onLayout", sHook);
            }
        } catch (Throwable t) { XposedBridge.log(TAG + "Loi StackView: " + t.getMessage()); }

        try {
            Class<?> iconCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BadgedImageView", cl);
            if (iconCls != null) {
                XC_MethodHook iHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof View) {
                            View v = (View) p.thisObject;
                            ensureSettings(v.getContext());
                            roundIcon(v);
                        }
                    }
                };
                XposedBridge.hookAllMethods(iconCls, "onFinishInflate", iHook);
                XposedBridge.hookAllMethods(iconCls, "onSizeChanged", iHook);
                XposedBridge.hookAllMethods(iconCls, "setRenderedBubble", iHook);
                XC_MethodHook clipHook = new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (cfgIconRadius > 0f && p.thisObject instanceof View && p.args != null && p.args.length > 0 && p.args[0] instanceof Canvas) {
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
                XposedBridge.hookAllMethods(iconCls, "dispatchDraw", clipHook);
            }
        } catch (Throwable t) { XposedBridge.log(TAG + "Loi BadgedIcon: " + t.getMessage()); }

        try {
            Class<?> scTx = XposedHelpers.findClassIfExists("android.view.SurfaceControl$Transaction", cl);
            if (scTx != null) {
                XposedBridge.hookAllMethods(scTx, "setCornerRadius", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (cfgFrameRadius > 0f && p.args != null && p.args.length >= 2 && p.args[1] instanceof Float) {
                            float oldR = (Float) p.args[1];
                            if (oldR > 0f && oldR < cfgFrameRadius) p.args[1] = cfgFrameRadius;
                        }
                    }
                });
            }
            Class<?> expCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BubbleExpandedView", cl);
            if (expCls != null) {
                XC_MethodHook fHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof ViewGroup) {
                            ViewGroup root = (ViewGroup) p.thisObject;
                            ensureSettings(root.getContext());
                            applyFrameRadius(p.thisObject, root);
                            root.post(() -> applyFrameRadius(p.thisObject, root));
                        }
                    }
                };
                XposedBridge.hookAllMethods(expCls, "onFinishInflate", fHook);
                XposedBridge.hookAllMethods(expCls, "applyThemeAttrs", fHook);
                XposedBridge.hookAllMethods(expCls, "updateHeight", fHook);
                XposedBridge.hookAllMethods(expCls, "update", fHook);
            }
        } catch (Throwable t) { XposedBridge.log(TAG + "Loi Frame: " + t.getMessage()); }

        try {
            XposedBridge.hookAllMethods(SurfaceControlViewHost.class, "setView", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args != null && p.args.length >= 2 && p.args[0] instanceof View && p.args[1] instanceof WindowManager.LayoutParams) {
                        View v = (View) p.args[0];
                        ensureSettings(v.getContext());
                        shrinkCaption(v, (WindowManager.LayoutParams) p.args[1]);
                    }
                }
            });
            XposedBridge.hookAllMethods(SurfaceControlViewHost.class, "relayout", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args != null && p.args.length >= 1 && p.args[0] instanceof WindowManager.LayoutParams) {
                        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) p.args[0];
                        if (cfgTopBarHeight >= 0 && lp.width > 400 && (lp.height == -2 || (lp.height > cfgTopBarHeight && lp.height <= 200))) {
                            lp.height = cfgTopBarHeight;
                        }
                    }
                }
            });
        } catch (Throwable t) { XposedBridge.log(TAG + "Loi CaptionHost: " + t.getMessage()); }
    }

    private void styleStack(Object stackObj) {
        try {
            boolean exp = false;
            try { exp = XposedHelpers.getBooleanField(stackObj, "mIsExpanded"); } catch (Throwable ignored) {}
            Object cont = XposedHelpers.getObjectField(stackObj, "mBubbleContainer");
            if (cont instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) cont;
                vg.setTranslationY((cfgShiftUpY > 0 && exp) ? -cfgShiftUpY : 0f);
                for (int i = 0; i < vg.getChildCount(); i++) roundIcon(vg.getChildAt(i));
            }
        } catch (Throwable ignored) {}
    }

    private void roundIcon(View v) {
        if (v == null || cfgIconRadius <= 0f) return;
        setRoundOutline(v, cfgIconRadius);
        try {
            Object inner = XposedHelpers.getObjectField(v, "mBubbleIcon");
            if (inner instanceof View) setRoundOutline((View) inner, cfgIconRadius);
        } catch (Throwable ignored) {}
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) setRoundOutline(vg.getChildAt(i), cfgIconRadius);
        }
    }

    private void shrinkCaption(View v, WindowManager.LayoutParams lp) {
        if (cfgTopBarHeight < 0) return;
        XposedBridge.log(TAG + "CaptionHost: view=" + v.getClass().getSimpleName() + " w=" + lp.width + " h=" + lp.height);
        if (lp.width > 400 && (lp.height == -2 || (lp.height > cfgTopBarHeight && lp.height <= 200))) {
            lp.height = cfgTopBarHeight;
            v.setMinimumHeight(cfgTopBarHeight);
            v.setPadding(v.getPaddingLeft(), 0, v.getPaddingRight(), 0);
            if (v instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) v;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View c = vg.getChildAt(i);
                    c.setMinimumHeight(cfgTopBarHeight);
                    c.setPadding(c.getPaddingLeft(), 0, c.getPaddingRight(), 0);
                    ViewGroup.LayoutParams clp = c.getLayoutParams();
                    if (clp != null && clp.height > cfgTopBarHeight) { clp.height = cfgTopBarHeight; c.setLayoutParams(clp); }
                }
            }
        }
    }

    private void applyFrameRadius(Object expObj, ViewGroup root) {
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

    private void hookZaloCaption(ClassLoader cl) {
        try {
            Class<?> capCls = XposedHelpers.findClassIfExists("com.android.internal.policy.DecorCaptionView", cl);
            if (capCls != null) {
                XposedBridge.hookAllMethods(capCls, "onMeasure", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof View) {
                            View v = (View) p.thisObject;
                            ensureSettings(v.getContext());
                            if (cfgTopBarHeight >= 0 && v.getMeasuredHeight() > cfgTopBarHeight) {
                                XposedHelpers.callMethod(v, "setMeasuredDimension", v.getMeasuredWidth(), cfgTopBarHeight);
                            }
                        }
                    }
                });
            }
        } catch (Throwable ignored) {}
    }

    private void setRoundOutline(View view, float radius) {
        try {
            view.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline out) {
                    if (v.getWidth() > 0 && v.getHeight() > 0) out.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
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
