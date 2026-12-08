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

    // Thong so mac dinh (se tu dong ghi vao SetEdit -> System Table de dai ca sua truc tiep)
    private static volatile int cfgShiftUpY = 115;       // zb_shift_y: keo cum bong bong len (px)
    private static volatile int cfgBottomMargin = 85;    // zb_bottom_margin: dem day chong cat thanh go chu (px)
    private static volatile float cfgIconRadius = 44f;   // zb_icon_radius: bo goc 2 o avatar & nut + (px)
    private static volatile float cfgFrameRadius = 110f; // zb_frame_radius: bo goc khung chat (px)
    private static volatile int cfgTopBarHeight = 32;    // zb_top_bar: do day thanh xam co dau ... phia tren (px)
    private static volatile int cfgSidePadding = 16;     // zb_side_padding: le ngang 2 ben khung chat (px)

    private static volatile boolean settingsInitialized = false;
    private static volatile int lastExpandedY = 225;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (PKG_SYSTEMUI.equals(lpparam.packageName)) {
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
                XposedBridge.log(TAG + "v4: Da ket noi SetEdit (Settings.System) thanh cong");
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

        // 1. BubblePositioner: Keo ca hang icon + khung chat len va giu dem day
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
                            float minTop = getStatusBarHeightPx() + 8f;
                            pt.y = Math.max(minTop, pt.y - cfgShiftUpY);
                        }
                    }
                });

                XposedBridge.hookAllMethods(positionerClass, "getExpandedViewY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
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

        // 2. BadgedImageView: Cat truc tiep Canvas de bo tron 2 o vuong avatar Zalo + nut +
        try {
            Class<?> badgedIconClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.bubbles.BadgedImageView", cl);
            if (badgedIconClass != null) {
                XC_MethodHook canvasClipHook = new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.thisObject instanceof View) {
                            View v = (View) param.thisObject;
                            ensureSettingsLoaded(v.getContext());
                            if (cfgIconRadius > 0f && param.args != null && param.args.length > 0 && param.args[0] instanceof Canvas) {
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

        // 3. TaskView & BubbleExpandedView: Ep bo tron SurfaceControl lop phan cung + khung bao
        try {
            Class<?> taskViewClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.taskview.TaskView", cl);
            if (taskViewClass != null) {
                XposedBridge.hookAllMethods(taskViewClass, "setCornerRadius", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (cfgFrameRadius > 0f && param.args != null && param.args.length > 0 && param.args[0] instanceof Float) {
                            float oldR = (Float) param.args[0];
                            if (oldR > 0f) {
                                param.args[0] = cfgFrameRadius;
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
            XposedBridge.log(TAG + "Loi TaskView/BubbleExpandedView: " + t.getMessage());
        }

        // 4. Thu mong thanh caption xam co dau ... (SurfaceControlViewHost trong WM Shell)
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
                        if (cfgTopBarHeight >= 0 && lp.height > cfgTopBarHeight && lp.height <= 180) {
                            lp.height = cfgTopBarHeight;
                        }
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi SurfaceControlViewHost: " + t.getMessage());
        }
    }

    private void shrinkCaptionWindow(View capView, WindowManager.LayoutParams lp) {
        if (cfgTopBarHeight < 0) return;
        // Thanh caption cua cua so noi/bong bong thuong cao 70px - 180px
        if (lp.height > cfgTopBarHeight && lp.height <= 180) {
            XposedBridge.log(TAG + "Thu mong thanh caption (" + capView.getClass().getSimpleName() + "): "
                    + lp.height + "px -> " + cfgTopBarHeight + "px");
            lp.height = cfgTopBarHeight;
            capView.setMinimumHeight(cfgTopBarHeight);
            capView.setPadding(capView.getPaddingLeft(), 0, capView.getPaddingRight(), 0);
            if (capView instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) capView;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View c = vg.getChildAt(i);
                    ViewGroup.LayoutParams clp = c.getLayoutParams();
                    if (clp != null && clp.height > cfgTopBarHeight) {
                        clp.height = cfgTopBarHeight;
                        c.setLayoutParams(clp);
                    }
                }
            }
        }
    }

    // Du phong neu HyperOS ve DecorCaptionView ben trong tien trinh Zalo
    private void hookZaloCaption(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> decorCaption = XposedHelpers.findClassIfExists(
                    "com.android.internal.policy.DecorCaptionView", lpparam.classLoader);
            if (decorCaption != null) {
                XposedBridge.hookAllMethods(decorCaption, "onMeasure", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.thisObject instanceof View) {
                            View v = (View) param.thisObject;
                            ensureSettingsLoaded(v.getContext());
                            if (cfgTopBarHeight >= 0 && v.getMeasuredHeight() > cfgTopBarHeight) {
                                XposedHelpers.callMethod(v, "setMeasuredDimension", v.getMeasuredWidth(), cfgTopBarHeight);
                            }
                        }
                    }
                });
            }
        } catch (Throwable ignored) {}
    }

    private void applyFrameRadius(Object expandedViewObj, ViewGroup root) {
        if (cfgFrameRadius <= 0f) return;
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
}
