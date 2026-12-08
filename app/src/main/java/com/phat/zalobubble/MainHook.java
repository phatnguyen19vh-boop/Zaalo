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
    private static final String PKG_SYSTEMUI = "com.android.systemui";
    private static final String PKG_ZALO = "com.zing.zalo";

    private static volatile int cfgShiftUpY = 125;       // zb_shift_y: keo cum bong bong len (px)
    private static volatile int cfgBottomMargin = 85;    // zb_bottom_margin: dem day chong cat thanh go chu (px)
    private static volatile float cfgIconRadius = 48f;   // zb_icon_radius: bo goc 2 o avatar & nut + (px)
    private static volatile float cfgFrameRadius = 115f; // zb_frame_radius: bo goc khung chat (px)
    private static volatile int cfgTopBarHeight = 28;    // zb_top_bar: do day thanh xam co dau ... phia tren (px)
    private static volatile int cfgSidePadding = 16;     // zb_side_padding: le ngang 2 ben khung chat (px)

    private static volatile boolean settingsInitialized = false;
    private static volatile int lastExpandedY = 215;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (PKG_SYSTEMUI.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "v4.1: Nap thanh cong vao SystemUI");
            hookSystemUIBubbles(lpparam);
        } else if (PKG_ZALO.equals(lpparam.packageName)) {
            hookZaloCaption(lpparam);
        }
    }

    private void ensureSettingsLoaded(Context rawCtx) {
        if (rawCtx == null) return;
        final Context ctx = rawCtx.getApplicationContext() != null ? rawCtx.getApplicationContext() : rawCtx;
        if (settingsInitialized) return;

        synchronized (MainHook.class) {
            if (settingsInitialized) return;
            settingsInitialized = true;
            try {
                ContentResolver cr = ctx.getContentResolver();
                initKey(cr, "zb_shift_y", cfgShiftUpY);
                initKey(cr, "zb_bottom_margin", cfgBottomMargin);
                initKey(cr, "zb_icon_radius", (int) cfgIconRadius);
                initKey(cr, "zb_frame_radius", (int) cfgFrameRadius);
                initKey(cr, "zb_top_bar", cfgTopBarHeight);
                initKey(cr, "zb_side_padding", cfgSidePadding);
                readAllKeys(cr);

                cr.registerContentObserver(Settings.System.CONTENT_URI, true,
                        new ContentObserver(new Handler(Looper.getMainLooper())) {
                            @Override
                            public void onChange(boolean selfChange, Uri uri) {
                                readAllKeys(cr);
                            }
                        });
                XposedBridge.log(TAG + "v4.1: Da ket noi SetEdit (Settings.System)");
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Loi khoi tao Settings: " + t.getMessage());
            }
        }
    }

    private void initKey(ContentResolver cr, String key, int defaultVal) {
        try {
            if (Settings.System.getString(cr, key) == null) {
                Settings.System.putInt(cr, key, defaultVal);
            }
        } catch (Throwable ignored) {}
    }

    private void readAllKeys(ContentResolver cr) {
        try {
            cfgShiftUpY = Settings.System.getInt(cr, "zb_shift_y", cfgShiftUpY);
            cfgBottomMargin = Settings.System.getInt(cr, "zb_bottom_margin", cfgBottomMargin);
            cfgIconRadius = Settings.System.getInt(cr, "zb_icon_radius", (int) cfgIconRadius);
            cfgFrameRadius = Settings.System.getInt(cr, "zb_frame_radius", (int) cfgFrameRadius);
            cfgTopBarHeight = Settings.System.getInt(cr, "zb_top_bar", cfgTopBarHeight);
            cfgSidePadding = Settings.System.getInt(cr, "zb_side_padding", cfgSidePadding);
        } catch (Throwable ignored) {}
    }

    private void hookSystemUIBubbles(XC_LoadPackage.LoadPackageParam lpparam) {
        ClassLoader cl = lpparam.classLoader;

        // 1. BubblePositioner: Keo khung chat len va giu dem day
        try {
            Class<?> positionerClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.bubbles.BubblePositioner", cl);
            if (positionerClass != null) {
                XposedBridge.hookAllMethods(positionerClass, "getExpandedBubbleXY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (cfgShiftUpY <= 0) return;
                        Object res = param.getResult();
                        if (res instanceof PointF) {
                            PointF pt = (PointF) res;
                            pt.y = Math.max(getStatusBarHeightPx() + 8f, pt.y - cfgShiftUpY);
                        }
                    }
                });

                XposedBridge.hookAllMethods(positionerClass, "getExpandedViewY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        int minSafeY = getStatusBarHeightPx() + 130;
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
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi BubblePositioner: " + t.getMessage());
        }

        // 2. BubbleStackView: Keo hang icon phia tren (mBubbleContainer) len + bo tron nut +
        try {
            Class<?> stackViewClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.bubbles.BubbleStackView", cl);
            if (stackViewClass != null) {
                XC_MethodHook stackHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.thisObject instanceof ViewGroup) {
                            ViewGroup stack = (ViewGroup) param.thisObject;
                            ensureSettingsLoaded(stack.getContext());
                            styleBubbleStackIcons(param.thisObject);
                        }
                    }
                };
                XposedBridge.hookAllMethods(stackViewClass, "showExpandedView", stackHook);
                XposedBridge.hookAllMethods(stackViewClass, "updateExpandedBubble", stackHook);
                XposedBridge.hookAllMethods(stackViewClass, "setExpanded", stackHook);
                XposedBridge.hookAllMethods(stackViewClass, "onLayout", stackHook);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi BubbleStackView: " + t.getMessage());
        }

        // 3. BadgedImageView: Bo tron ca lop vo lan mBubbleIcon ben trong
        try {
            Class<?> badgedIconClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.bubbles.BadgedImageView", cl);
            if (badgedIconClass != null) {
                XC_MethodHook iconHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.thisObject instanceof View) {
                            View v = (View) param.thisObject;
                            ensureSettingsLoaded(v.getContext());
                            roundIconView(v);
                        }
                    }
                };
                XposedBridge.hookAllMethods(badgedIconClass, "onFinishInflate", iconHook);
                XposedBridge.hookAllMethods(badgedIconClass, "onSizeChanged", iconHook);
                XposedBridge.hookAllMethods(badgedIconClass, "setRenderedBubble", iconHook);

                XC_MethodHook canvasClipHook = new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (cfgIconRadius > 0f && param.thisObject instanceof View
                                && param.args != null && param.args.length > 0 && param.args[0] instanceof Canvas) {
                            View v = (View) param.thisObject;
                            int w = v.getWidth();
                            int h = v.getHeight();
                            if (w > 0 && h > 0) {
                                Canvas c = (Canvas) param.args[0];
                                int sc = c.save();
                                Path path = new Path();
                                float r = Math.min(cfgIconRadius, Math.min(w, h) / 2f);
                                path.addRoundRect(new RectF(0f, 0f, w, h), r, r, Path.Direction.CW);
                                c.clipPath(path);
                                param.setObjectExtra("sc", sc);
                            }
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object sc = param.getObjectExtra("sc");
                        if (sc instanceof Integer && param.args != null && param.args.length > 0 && param.args[0] instanceof Canvas) {
                            ((Canvas) param.args[0]).restoreToCount((Integer) sc);
                        }
                    }
                };
                XposedBridge.hookAllMethods(badgedIconClass, "draw", canvasClipHook);
                XposedBridge.hookAllMethods(badgedIconClass, "dispatchDraw", canvasClipHook);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi BadgedImageView: " + t.getMessage());
        }

        // 4. Ep bo tron lop phan cung SurfaceControl.Transaction + BubbleExpandedView
        try {
            Class<?> scTxClass = XposedHelpers.findClassIfExists(
                    "android.view.SurfaceControl$Transaction", cl);
            if (scTxClass != null) {
                XposedBridge.hookAllMethods(scTxClass, "setCornerRadius", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (cfgFrameRadius > 0f && param.args != null && param.args.length >= 2 && param.args[1] instanceof Float) {
                            float oldR = (Float) param.args[1];
                            if (oldR > 0f && oldR < cfgFrameRadius) {
                                param.args[1] = cfgFrameRadius;
                            }
                        }
                    }
                });
            }

            Class<?> expandedViewClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.bubbles.BubbleExpandedView", cl);
            if (expandedViewClass != null) {
                XC_MethodHook frameStyleHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.thisObject instanceof ViewGroup) {
                            ViewGroup root = (ViewGroup) param.thisObject;
                            ensureSettingsLoaded(root.getContext());
                            applyFrameRadius(param.thisObject, root);
                            root.post(() -> applyFrameRadius(param.thisObject, root));
                        }
                    }
                };
                XposedBridge.hookAllMethods(expandedViewClass, "onFinishInflate", frameStyleHook);
                XposedBridge.hookAllMethods(expandedViewClass, "applyThemeAttrs", frameStyleHook);
                XposedBridge.hookAllMethods(expandedViewClass, "updateHeight", frameStyleHook);
                XposedBridge.hookAllMethods(expandedViewClass, "update", frameStyleHook);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi SurfaceControl/BubbleExpandedView: " + t.getMessage());
        }

        // 5. Thu mong thanh caption xam co dau ... (ca WRAP_CONTENT = -2)
        try {
            XposedBridge.hookAllMethods(SurfaceControlViewHost.class, "setView", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length >= 2
                            && param.args[0] instanceof View && param.args[1] instanceof WindowManager.LayoutParams) {
                        View capView = (View) param.args[0];
                        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) param.args[1];
                        ensureSettingsLoaded(capView.getContext());
                        shrinkCaptionWindow(capView, lp);
                    }
                }
            });

            XposedBridge.hookAllMethods(SurfaceControlViewHost.class, "relayout", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length >= 1 && param.args[0] instanceof WindowManager.LayoutParams) {
                        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) param.args[0];
                        if (cfgTopBarHeight >= 0 && lp.width > 400 && (lp.height == WindowManager.LayoutParams.WRAP_CONTENT || (lp.height > cfgTopBarHeight && lp.height <= 200))) {
                            lp.height = cfgTopBarHeight;
                        }
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi SurfaceControlViewHost: " + t.getMessage());
        }
    }

    private void styleBubbleStackIcons(Object stackObj) {
        try {
            boolean isExpanded = false;
            try { isExpanded = XposedHelpers.getBooleanField(stackObj, "mIsExpanded"); } catch (Throwable ignored) {}

            Object containerObj = XposedHelpers.getObjectField(stackObj, "mBubbleContainer");
            if (containerObj instanceof ViewGroup) {
                ViewGroup container = (ViewGroup) containerObj;
                // Dich hang icon len tren khi dang mo rong
                if (cfgShiftUpY > 0 && isExpanded) {
                    container.setTranslationY(-cfgShiftUpY);
                } else if (!isExpanded) {
                    container.setTranslationY(0f);
                }
                // Bo tron tat ca icon ben trong (ca avatar Zalo lan nut +)
                for (int i = 0; i < container.getChildCount(); i++) {
                    roundIconView(container.getChildAt(i));
                }
            }
        } catch (Throwable ignored) {}
    }

    private void roundIconView(View v) {
        if (v == null || cfgIconRadius <= 0f) return;
        applyRoundedOutline(v, cfgIconRadius);
        try {
            Object innerIcon = XposedHelpers.getObjectField(v, "mBubbleIcon");
            if (innerIcon instanceof View) {
                applyRoundedOutline((View) innerIcon, cfgIconRadius);
            }
        } catch (Throwable ignored) {}
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                applyRoundedOutline(vg.getChildAt(i), cfgIconRadius);
            }
        }
    }

    private void shrinkCaptionWindow(View capView, WindowManager.LayoutParams lp) {
        if (cfgTopBarHeight < 0) return;
        XposedBridge.log(TAG + "CaptionHost: view=" + capView.getClass().getSimpleName() + " w=" + lp.width + " h=" + lp.height);
        if (lp.width > 400 && (lp.height == WindowManager.LayoutParams.WRAP_CONTENT || (lp.height > cfgTopBarHeight && lp.height <= 200))) {
            lp.height = cfgTopBarHeight;
            capView.setMinimumHeight(cfgTopBarHeight);
            capView.setPadding(capView.getPaddingLeft(), 0, capView.getPaddingRight(), 0);
            if (capView instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) capView;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View c = vg.getChildAt(i);
                    c.setMinimumHeight(cfgTopBarHeight);
                    c.setPadding(c.getPaddingLeft(), 0, c.getPaddingRight(), 0);
                    ViewGroup.LayoutParams clp = c.getLayoutParams();
                    if (clp != null && clp.height > cfgTopBarHeight) {
                        clp.height = cfgTopBarHeight;
                        c.setLayoutParams(clp);
                    }
                }
            }
        }
    }

    private void applyFrameRadius(Object expandedViewObj, ViewGroup root) {
        if (cfgFrameRadius <= 0f) return;
        float r = cfgFrameRadius;
        try { XposedHelpers.setFloatField(expandedViewObj, "mCornerRadius", r); } catch (Throwable ignored) {}
        try {
            Object taskView = XposedHelpers.getObjectField(expandedViewObj, "mTaskView");
            if (taskView != null) {
                try { XposedHelpers.callMethod(taskView, "setCornerRadi
