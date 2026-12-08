package com.phat.zalobubble;

import android.app.Notification;
import android.content.res.Resources;
import android.graphics.Outline;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    private static final String TAG = "[ZaloBubbleMod] ";
    private static final String PKG_SYSTEMUI = "com.android.systemui";
    private static final String PKG_ZALO = "com.zing.zalo";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (PKG_ZALO.equals(lpparam.packageName)) {
            hookZaloBubbleMetadata(lpparam);
        } else if (PKG_SYSTEMUI.equals(lpparam.packageName)) {
            hookSystemUIBubbles(lpparam);
        }
    }

    /**
     * Tang 1: Ep Zalo khai bao desiredHeight lon hon khi tao BubbleMetadata
     */
    private void hookZaloBubbleMetadata(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> builderClass = Notification.BubbleMetadata.Builder.class;

            XposedBridge.hookAllMethods(builderClass, "setDesiredHeight", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length > 0 && param.args[0] instanceof Integer) {
                        int oldDp = (Integer) param.args[0];
                        if (oldDp != HookConfig.ZALO_DESIRED_HEIGHT_DP) {
                            param.args[0] = HookConfig.ZALO_DESIRED_HEIGHT_DP;
                            log("Zalo setDesiredHeight: " + oldDp + "dp -> " + HookConfig.ZALO_DESIRED_HEIGHT_DP + "dp");
                        }
                    }
                }
            });

            XposedBridge.hookAllMethods(builderClass, "build", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        XposedHelpers.callMethod(param.thisObject, "setDesiredHeight", HookConfig.ZALO_DESIRED_HEIGHT_DP);
                    } catch (Throwable ignored) {
                    }
                }
            });

            log("Da hook thanh cong Notification.BubbleMetadata.Builder trong Zalo");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi hook Zalo: " + t.getMessage());
        }
    }

    /**
     * Tang 2: Hook SystemUI de keo khung len, giam vien tren va bo tron goc
     */
    private void hookSystemUIBubbles(XC_LoadPackage.LoadPackageParam lpparam) {
        ClassLoader cl = lpparam.classLoader;

        // 1. Hook BubblePositioner: Keo Y len, giam pointer height, chinh chieu cao & le ngang
        try {
            Class<?> positionerClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.bubbles.BubblePositioner", cl);

            if (positionerClass != null) {
                // Keo khung len tren bang getExpandedViewY
                if (HookConfig.SHIFT_UP_Y_PX > 0) {
                    XposedBridge.hookAllMethods(positionerClass, "getExpandedViewY", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object res = param.getResult();
                            int minSafeY = getStatusBarHeightPx() + 120; // Khong de len status bar + hang icon
                            if (res instanceof Float) {
                                float orig = (Float) res;
                                float target = Math.max(minSafeY, orig - HookConfig.SHIFT_UP_Y_PX);
                                param.setResult(target);
                                log("getExpandedViewY(float): " + orig + " -> " + target);
                            } else if (res instanceof Integer) {
                                int orig = (Integer) res;
                                int target = Math.max(minSafeY, orig - HookConfig.SHIFT_UP_Y_PX);
                                param.setResult(target);
                                log("getExpandedViewY(int): " + orig + " -> " + target);
                            }
                        }
                    });
                }

                // Giam khoang ho mui ten phia tren (getPointerSize / getExpandedViewYTopAligned)
                if (HookConfig.OVERRIDE_POINTER_HEIGHT_PX >= 0) {
                    XposedBridge.hookAllMethods(positionerClass, "getPointerSize", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object res = param.getResult();
                            if (res instanceof Integer) {
                                param.setResult(HookConfig.OVERRIDE_POINTER_HEIGHT_PX);
                            } else if (res instanceof Float) {
                                param.setResult((float) HookConfig.OVERRIDE_POINTER_HEIGHT_PX);
                            }
                        }
                    });
                }

                // Dieu chinh chieu cao khung (co tran an toan de khong dinh day)
                XposedBridge.hookAllMethods(positionerClass, "getExpandedViewHeight", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object res = param.getResult();
                        float maxAllowed = getScreenHeightPx() * HookConfig.MAX_SCREEN_HEIGHT_RATIO;
                        if (res instanceof Float) {
                            float orig = (Float) res;
                            float target = Math.min(orig * HookConfig.HEIGHT_SCALE, maxAllowed);
                            param.setResult(target);
                        } else if (res instanceof Integer) {
                            int orig = (Integer) res;
                            int target = Math.min((int) (orig * HookConfig.HEIGHT_SCALE), (int) maxAllowed);
                            param.setResult(target);
                        }
                    }
                });

                XposedBridge.hookAllMethods(positionerClass, "getMaxExpandedViewHeight", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object res = param.getResult();
                        int maxAllowed = (int) (getScreenHeightPx() * HookConfig.MAX_SCREEN_HEIGHT_RATIO);
                        if (res instanceof Integer) {
                            param.setResult(maxAllowed);
                        } else if (res instanceof Float) {
                            param.setResult((float) maxAllowed);
                        }
                    }
                });

                // Chinh le ngang 2 ben
                if (HookConfig.OVERRIDE_SIDE_PADDING_PX >= 0) {
                    XposedBridge.hookAllMethods(positionerClass, "getExpandedViewContainerPadding", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object res = param.getResult();
                            if (res instanceof int[]) {
                                int[] pad = (int[]) res;
                                if (pad.length >= 4) {
                                    pad[0] = HookConfig.OVERRIDE_SIDE_PADDING_PX; // left
                                    pad[2] = HookConfig.OVERRIDE_SIDE_PADDING_PX; // right
                                    param.setResult(pad);
                                }
                            }
                        }
                    });
                }

                log("Da hook thanh cong BubblePositioner trong SystemUI");
            } else {
                log("Khong tim thay BubblePositioner tren ROM nay");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi hook BubblePositioner: " + t.getMessage());
        }

        // 2. Hook BubbleExpandedView: Bo tron khung + giam do day vien tren
        try {
            Class<?> expandedViewClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.bubbles.BubbleExpandedView", cl);

            if (expandedViewClass != null) {
                XC_MethodHook styleHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        applyExpandedViewStyling(param.thisObject);
                    }
                };

                XposedBridge.hookAllMethods(expandedViewClass, "onFinishInflate", styleHook);
                XposedBridge.hookAllMethods(expandedViewClass, "applyThemeAttrs", styleHook);
                XposedBridge.hookAllMethods(expandedViewClass, "initialize", styleHook);
                XposedBridge.hookAllMethods(expandedViewClass, "update", styleHook);
                XposedBridge.hookAllMethods(expandedViewClass, "updateHeight", styleHook);

                log("Da hook thanh cong BubbleExpandedView trong SystemUI");
            } else {
                log("Khong tim thay BubbleExpandedView tren ROM nay");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi hook BubbleExpandedView: " + t.getMessage());
        }

        // 3. Chan TaskView bi he thong reset cornerRadius ve gia tri cu
        if (HookConfig.OVERRIDE_CORNER_RADIUS_PX >= 0f) {
            try {
                Class<?> taskViewClass = XposedHelpers.findClassIfExists(
                        "com.android.wm.shell.taskview.TaskView", cl);
                if (taskViewClass != null) {
                    XposedBridge.hookAllMethods(taskViewClass, "setCornerRadius", new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (param.args != null && param.args.length > 0 && param.args[0] instanceof Float) {
                                float oldR = (Float) param.args[0];
                                // Chi ep khi dang trong khung bubble (gia tri > 0) de tranh anh huong man hinh khac
                                if (oldR > 0f && oldR < HookConfig.OVERRIDE_CORNER_RADIUS_PX) {
                                    param.args[0] = HookConfig.OVERRIDE_CORNER_RADIUS_PX;
                                }
                            }
                        }
                    });
                    log("Da hook thanh cong TaskView.setCornerRadius");
                }
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Loi hook TaskView: " + t.getMessage());
            }
        }
    }

    private void applyExpandedViewStyling(Object expandedViewObj) {
        if (!(expandedViewObj instanceof ViewGroup)) return;
        ViewGroup root = (ViewGroup) expandedViewObj;

        // A. Bo tron khung (ca BubbleExpandedView, mExpandedViewContainer va mTaskView)
        if (HookConfig.OVERRIDE_CORNER_RADIUS_PX >= 0f) {
            final float radius = HookConfig.OVERRIDE_CORNER_RADIUS_PX;

            try {
                XposedHelpers.setFloatField(expandedViewObj, "mCornerRadius", radius);
            } catch (Throwable ignored) {}

            // Ap dung bo goc truc tiep len mTaskView
            try {
                Object taskView = XposedHelpers.getObjectField(expandedViewObj, "mTaskView");
                if (taskView != null) {
                    try {
                        XposedHelpers.callMethod(taskView, "setCornerRadius", radius);
                    } catch (Throwable ignored) {}
                    if (taskView instanceof View) {
                        applyRoundedOutline((View) taskView, radius);
                    }
                }
            } catch (Throwable ignored) {}

            // Ap dung bo goc len mExpandedViewContainer (khung bao quanh TaskView)
            try {
                Object container = XposedHelpers.getObjectField(expandedViewObj, "mExpandedViewContainer");
                if (container instanceof View) {
                    applyRoundedOutline((View) container, radius);
                }
            } catch (Throwable ignored) {}

            applyRoundedOutline(root, radius);
        }

        // B. Giam do day vien phia tren (thanh mau xam co dau 3 cham ...)
        if (HookConfig.SHRINK_TOP_BAR) {
            try {
                // Giam padding tren cua root
                if (root.getPaddingTop() > 8) {
                    root.setPadding(root.getPaddingLeft(), 4, root.getPaddingRight(), root.getPaddingBottom());
                }

                // An hoac thu nho mPointerView
                try {
                    Object pointerObj = XposedHelpers.getObjectField(expandedViewObj, "mPointerView");
                    if (pointerObj instanceof View) {
                        View pointer = (View) pointerObj;
                        ViewGroup.LayoutParams lp = pointer.getLayoutParams();
                        if (lp != null && lp.height > HookConfig.OVERRIDE_POINTER_HEIGHT_PX && HookConfig.OVERRIDE_POINTER_HEIGHT_PX >= 0) {
                            lp.height = HookConfig.OVERRIDE_POINTER_HEIGHT_PX;
                            pointer.setLayoutParams(lp);
                        }
                    }
                } catch (Throwable ignored) {}

                // Quet cac view con de thu mong thanh handle/caption phia tren
                shrinkHeaderCandidates(root, 0);
            } catch (Throwable t) {
                log("Loi shrink top bar: " + t.getMessage());
            }
        }
    }

    private void shrinkHeaderCandidates(ViewGroup parent, int depth) {
        if (depth > 2) return;
        int count = parent.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = parent.getChildAt(i);
            if (child == null) continue;
            String clsName = child.getClass().getSimpleName();
            String resName = getResNameSafe(child);

            // Bo qua TaskView / SurfaceView
            if (clsName.contains("TaskView") || clsName.contains("SurfaceView")) {
                continue;
            }

            ViewGroup.LayoutParams lp = child.getLayoutParams();
            int curH = (lp != null && lp.height > 0) ? lp.height : child.getHeight();

            // Nhan dien thanh caption/handle/header phia tren (vi tri dau hoac ten chua handle/caption/header/bar/top)
            boolean nameMatch = resName.contains("handle") || resName.contains("caption")
                    || resName.contains("header") || resName.contains("top")
                    || resName.contains("bar") || resName.contains("drag")
                    || clsName.toLowerCase().contains("caption") || clsName.toLowerCase().contains("handle");

            if ((nameMatch || (depth <= 1 && i == 0 && curH > HookConfig.TOP_BAR_HEIGHT_PX && curH < 240))
                    && lp != null) {
                if (lp.height > HookConfig.TOP_BAR_HEIGHT_PX) {
                    log("Thu mong vien tren: " + clsName + " (" + resName + ") " + lp.height + "px -> " + HookConfig.TOP_BAR_HEIGHT_PX + "px");
                    lp.height = HookConfig.TOP_BAR_HEIGHT_PX;
                    child.setLayoutParams(lp);
                    child.setMinimumHeight(HookConfig.TOP_BAR_HEIGHT_PX);
                    if (child.getPaddingTop() > 4 || child.getPaddingBottom() > 4) {
                        child.setPadding(child.getPaddingLeft(), 2, child.getPaddingRight(), 2);
                    }
                }
            }

            if (child instanceof ViewGroup) {
                shrinkHeaderCandidates((ViewGroup) child, depth + 1);
            }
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
            if (id != View.NO_ID && id != 0) {
                return v.getResources().getResourceEntryName(id).toLowerCase();
            }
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

    private void log(String msg) {
        if (HookConfig.DEBUG) {
            XposedBridge.log(TAG + msg);
        }
    }
}
