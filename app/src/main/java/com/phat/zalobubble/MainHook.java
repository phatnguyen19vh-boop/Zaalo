package com.phat.zalobubble;

import android.app.Notification;
import android.content.res.Resources;
import android.util.DisplayMetrics;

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
     * Tang 1 (An toan cao): Ep Zalo khai bao desiredHeight lon hon khi tao BubbleMetadata
     */
    private void hookZaloBubbleMetadata(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> builderClass = Notification.BubbleMetadata.Builder.class;

            XposedBridge.hookAllMethods(builderClass, "setDesiredHeight", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length > 0 && param.args[0] instanceof Integer) {
                        int oldDp = (Integer) param.args[0];
                        if (oldDp < HookConfig.ZALO_DESIRED_HEIGHT_DP) {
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
     * Tang 2 (Can thiep khung hien thi): Hook BubblePositioner & BubbleExpandedView trong SystemUI
     */
    private void hookSystemUIBubbles(XC_LoadPackage.LoadPackageParam lpparam) {
        ClassLoader cl = lpparam.classLoader;

        // 1. Hook BubblePositioner de noi rong chieu cao va giam padding
        try {
            Class<?> positionerClass = XposedHelpers.findClassIfExists(
                    "com.android.wm.shell.bubbles.BubblePositioner", cl);

            if (positionerClass != null) {
                // Noi rong getExpandedViewHeight
                XposedBridge.hookAllMethods(positionerClass, "getExpandedViewHeight", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object res = param.getResult();
                        if (res instanceof Float) {
                            float orig = (Float) res;
                            float maxAllowed = getScreenHeightPx() * HookConfig.MAX_SCREEN_HEIGHT_RATIO;
                            float target = Math.min(orig * HookConfig.HEIGHT_SCALE, maxAllowed);
                            if (target > orig) {
                                param.setResult(target);
                                log("getExpandedViewHeight(float): " + orig + " -> " + target);
                            }
                        } else if (res instanceof Integer) {
                            int orig = (Integer) res;
                            int maxAllowed = (int) (getScreenHeightPx() * HookConfig.MAX_SCREEN_HEIGHT_RATIO);
                            int target = Math.min((int) (orig * HookConfig.HEIGHT_SCALE), maxAllowed);
                            if (target > orig) {
                                param.setResult(target);
                                log("getExpandedViewHeight(int): " + orig + " -> " + target);
                            }
                        }
                    }
                });

                // Noi rong getMaxExpandedViewHeight
                XposedBridge.hookAllMethods(positionerClass, "getMaxExpandedViewHeight", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object res = param.getResult();
                        int maxAllowed = (int) (getScreenHeightPx() * HookConfig.MAX_SCREEN_HEIGHT_RATIO);
                        if (res instanceof Integer && (Integer) res < maxAllowed) {
                            param.setResult(maxAllowed);
                        } else if (res instanceof Float && (Float) res < maxAllowed) {
                            param.setResult((float) maxAllowed);
                        }
                    }
                });

                // Giam padding ngang de khung rong hon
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
                log("Khong tim thay com.android.wm.shell.bubbles.BubblePositioner tren ROM nay");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi hook BubblePositioner: " + t.getMessage());
        }

        // 2. Hook BubbleExpandedView de chinh bo goc (neu bat)
        if (HookConfig.OVERRIDE_CORNER_RADIUS_PX >= 0f) {
            try {
                Class<?> expandedViewClass = XposedHelpers.findClassIfExists(
                        "com.android.wm.shell.bubbles.BubbleExpandedView", cl);

                if (expandedViewClass != null) {
                    XposedBridge.hookAllMethods(expandedViewClass, "applyThemeAttrs", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            try {
                                XposedHelpers.setFloatField(
                                        param.thisObject, "mCornerRadius", HookConfig.OVERRIDE_CORNER_RADIUS_PX);
                            } catch (Throwable ignored) {
                            }
                        }
                    });
                    log("Da hook thanh cong BubbleExpandedView trong SystemUI");
                }
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Loi hook BubbleExpandedView: " + t.getMessage());
            }
        }
    }

    private int getScreenHeightPx() {
        DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
        return Math.max(dm.widthPixels, dm.heightPixels);
    }

    private void log(String msg) {
        if (HookConfig.DEBUG) {
            XposedBridge.log(TAG + msg);
        }
    }
}
