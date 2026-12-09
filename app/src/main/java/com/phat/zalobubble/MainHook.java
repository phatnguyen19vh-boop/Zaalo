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
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.SurfaceControlViewHost;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    private static final String TAG = "[ZaloBubbleMod] ";

    // Thong so dong bo qua SetEdit (Settings.System)
    private static volatile int cfgTopMargin = 8;        // zb_top_margin: mep tren icon cach status bar (px)
    private static volatile int cfgGap = 10;             // zb_gap: khoang ho giua day icon va khung chat (px)
    private static volatile int cfgBottomMargin = 65;    // zb_bottom_margin: dem day chong cat thanh go chu (px)
    private static volatile float cfgIconRadius = 42f;   // zb_icon_radius: bo goc 2 o avatar & nut + (px)
    private static volatile float cfgFrameRadius = 115f; // zb_frame_radius: bo goc khung chat (px)
    private static volatile int cfgTopBarHeight = 32;    // zb_top_bar: do day thanh xam co dau ... phia tren (px)
    private static volatile int cfgSidePadding = 16;     // zb_side_padding: le ngang 2 ben khung chat (px)

    private static volatile boolean settingsInit = false;
    private static volatile int lastBubbleRowHeight = 132;
    private static volatile int lastExpandedY = 260;
    private static final Set<String> loggedItems = Collections.newSetFromMap(new ConcurrentHashMap<>());

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if ("com.android.systemui".equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "v4.4: Nap thanh cong vao SystemUI");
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
                initKey(cr, "zb_top_margin", cfgTopMargin);
                initKey(cr, "zb_gap", cfgGap);
                initKey(cr, "zb_bottom_margin", cfgBottomMargin);
                initKey(cr, "zb_icon_radius", (int) cfgIconRadius);
                initKey(cr, "zb_frame_radius", (int) cfgFrameRadius);
                initKey(cr, "zb_top_bar", cfgTopBarHeight);
                initKey(cr, "zb_side_padding", cfgSidePadding);
                readKeys(cr);
                cr.registerContentObserver(Settings.System.CONTENT_URI, true,
                        new ContentObserver(new Handler(Looper.getMainLooper())) {
                            @Override
                            public void onChange(boolean selfChange, Uri uri) {
                                readKeys(cr);
                            }
                        });
                XposedBridge.log(TAG + "v4.4: Da ket noi SetEdit (top=" + cfgTopMargin + ", gap=" + cfgGap + ", topBar=" + cfgTopBarHeight + ")");
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Loi Settings: " + t.getMessage());
            }
        }
    }

    private void initKey(ContentResolver cr, String k, int def) {
        try {
            if (Settings.System.getString(cr, k) == null) Settings.System.putInt(cr, k, def);
        } catch (Throwable ignored) {}
    }

    private void readKeys(ContentResolver cr) {
        try {
            cfgTopMargin = Settings.System.getInt(cr, "zb_top_margin", cfgTopMargin);
            cfgGap = Settings.System.getInt(cr, "zb_gap", cfgGap);
            cfgBottomMargin = Settings.System.getInt(cr, "zb_bottom_margin", cfgBottomMargin);
            cfgIconRadius = Settings.System.getInt(cr, "zb_icon_radius", (int) cfgIconRadius);
            cfgFrameRadius = Settings.System.getInt(cr, "zb_frame_radius", (int) cfgFrameRadius);
            cfgTopBarHeight = Settings.System.getInt(cr, "zb_top_bar", cfgTopBarHeight);
            cfgSidePadding = Settings.System.getInt(cr, "zb_side_padding", cfgSidePadding);
        } catch (Throwable ignored) {}
    }

    private int computeTargetIconTop() {
        return getStatusBarH() + cfgTopMargin;
    }

    private int computeTargetChatTop() {
        return computeTargetIconTop() + lastBubbleRowHeight + cfgGap;
    }

    private void hookSystemUI(ClassLoader cl) {
        // 1. BubblePositioner: Dinh vi chinh xac hang icon va khung chat theo zb_top_margin & zb_gap
        try {
            Class<?> posCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BubblePositioner", cl);
            if (posCls != null) {
                XposedBridge.hookAllMethods(posCls, "getExpandedBubbleXY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.getResult() instanceof PointF) {
                            PointF pt = (PointF) p.getResult();
                            pt.y = computeTargetIconTop();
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
                        if (cfgSidePadding >= 0 && p.getResult() instanceof int[]) {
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

        // 2. BubbleStackView: Can chinh mBubbleContainer dung toa do targetIconTop & bo tron icon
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
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi StackView: " + t.getMessage());
        }

        // 3. BadgedImageView: Chan ghi de OutlineProvider + cat Canvas de bo tron 2 o vuong phia tren
        try {
            Class<?> iconCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BadgedImageView", cl);
            if (iconCls != null) {
                XC_MethodHook iHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (p.thisObject instanceof View) {
                            View v = (View) p.thisObject;
                            ensureSettings(v.getContext());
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

        // 4. BubbleExpandedView: An pointer_view (30px khoang ho thua) + bo tron khung chat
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
                            styleExpandedView(p.thisObject, root);
                            root.post(() -> styleExpandedView(p.thisObject, root));
                        }
                    }
                };
                XposedBridge.hookAllMethods(expCls, "onFinishInflate", fHook);
                XposedBridge.hookAllMethods(expCls, "applyThemeAttrs", fHook);
                XposedBridge.hookAllMethods(expCls, "updateHeight", fHook);
                XposedBridge.hookAllMethods(expCls, "update", fHook);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi ExpandedView: " + t.getMessage());
        }

        // 5. Thu mong thanh caption xam co dau ... (hook Resources dimens + LayoutInflater + SurfaceControlViewHost)
        hookCaptionDimensAndViews(cl);
    }

    private void hookCaptionDimensAndViews(ClassLoader cl) {
        // 5A. Hook Resources.getDimensionPixelSize / getDimension cho cac dimen caption cua WM Shell
        try {
            XC_MethodHook dimenHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (cfgTopBarHeight < 0 || p.args == null || p.args.length == 0 || !(p.args[0] instanceof Integer)) return;
                    int id = (Integer) p.args[0];
                    if (id == 0) return;
                    try {
                        Resources res = (Resources) p.thisObject;
                        String name = res.getResourceEntryName(id);
                        if (name != null) {
                            String low = name.toLowerCase();
                            if ((low.contains("caption") || low.contains("app_handle") || low.contains("app_header") || low.contains("window_decor"))
                                    && !low.contains("status") && !low.contains("nav")) {
                                Object orig = p.getResult();
                                if (orig instanceof Integer && (Integer) orig > cfgTopBarHeight && (Integer) orig < 220) {
                                    if (loggedItems.add("dimen:" + name)) {
                                        XposedBridge.log(TAG + "Thu mong dimen caption: " + name + " (" + orig + " -> " + cfgTopBarHeight + ")");
                                    }
                                    p.setResult(cfgTopBarHeight);
                                } else if (orig instanceof Float && (Float) orig > cfgTopBarHeight && (Float) orig < 220f) {
                                    p.setResult((float) cfgTopBarHeight);
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            };
            XposedBridge.hookAllMethods(Resources.class, "getDimensionPixelSize", dimenHook);
            XposedBridge.hookAllMethods(Resources.class, "getDimension", dimenHook);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi hook Resources: " + t.getMessage());
        }

        // 5B. Hook LayoutInflater.inflate de bat va thu mong layout caption/handle khi vua tao
        try {
            XposedBridge.hookAllMethods(LayoutInflater.class, "inflate", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (cfgTopBarHeight < 0 || p.args == null || p.args.length == 0 || !(p.args[0] instanceof Integer)) return;
                    if (!(p.getResult() instanceof View)) return;
                    int resId = (Integer) p.args[0];
                    if (resId == 0) return;
                    View v = (View) p.getResult();
                    try {
                        String name = v.getResources().getResourceEntryName(resId);
                        if (name != null) {
                            String low = name.toLowerCase();
                            if ((low.contains("caption") || low.contains("decor") || low.contains("handle") || low.contains("bubble"))
                                    && !low.contains("status") && !low.contains("qs") && !low.contains("notif")) {
                                if (loggedItems.add("layout:" + name)) {
                                    XposedBridge.log(TAG + "Inflate layout: " + name + " (" + v.getClass().getSimpleName() + ")");
                                }
                                if (low.contains("caption") || low.contains("decor") || low.contains("handle") || low.contains("header")) {
                                    shrinkViewTreeHeight(v, cfgTopBarHeight);
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi hook LayoutInflater: " + t.getMessage());
        }

        // 5C. Hook SurfaceControlViewHost.setView & relayout
        try {
            XposedBridge.hookAllMethods(SurfaceControlViewHost.class, "setView", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args != null && p.args.length >= 2 && p.args[0] instanceof View && p.args[1] instanceof WindowManager.LayoutParams) {
                        View v = (View) p.args[0];
                        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) p.args[1];
                        ensureSettings(v.getContext());
                        XposedBridge.log(TAG + "SCViewHost.setView: " + v.getClass().getName() + " w=" + lp.width + " h=" + lp.height);
                        if (cfgTopBarHeight >= 0 && (lp.height == -2 || (lp.height > cfgTopBarHeight && lp.height <= 220))) {
                            lp.height = cfgTopBarHeight;
                            shrinkViewTreeHeight(v, cfgTopBarHeight);
                        }
                    }
                }
            });

            XposedBridge.hookAllMethods(SurfaceControlViewHost.class, "relayout", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args != null && p.args.length >= 1 && p.args[0] instanceof WindowManager.LayoutParams) {
                        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) p.args[0];
                        if (cfgTopBarHeight >= 0 && (lp.height == -2 || (lp.height > cfgTopBarHeight && lp.height <= 220))) {
                            lp.height = cfgTopBarHeight;
                        }
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi SCViewHost: " + t.getMessage());
        }
    }

    private void shrinkViewTreeHeight(View v, int targetH) {
        if (v == null || targetH < 0) return;
        v.setMinimumHeight(targetH);
        v.setPadding(v.getPaddingLeft(), 0, v.getPaddingRight(), 0);
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null && (lp.height == -2 || lp.height > targetH)) {
            lp.height = targetH;
            v.setLayoutParams(lp);
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View c = vg.getChildAt(i);
                c.setMinimumHeight(targetH);
                c.setPadding(c.getPaddingLeft(), 0, c.getPaddingRight(), 0);
                ViewGroup.LayoutParams clp = c.getLayoutParams();
                if (clp != null && clp.height > targetH) {
                    clp.height = targetH;
                    c.setLayoutParams(clp);
                }
            }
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
        // 1. Thu gon pointer_view (30px) ve 0px de khong tao khoang ho giua icon va khung chat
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

        // 2. Bo tron khung chat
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
