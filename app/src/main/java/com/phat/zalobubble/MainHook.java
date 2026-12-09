package com.phat.zalobubble;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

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
    private static final String ACTION_UPDATE_CONFIG = "com.phat.zalobubble.UPDATE_CONFIG";

    // Gia tri mac dinh cho nut "Mac dinh"
    private static final int DEF_TOP_MARGIN = -40;
    private static final int DEF_GAP = -35;
    private static final int DEF_TOP_BAR = 44;
    private static final int DEF_BOTTOM_MARGIN = 65;
    private static final int DEF_ICON_RADIUS = 60;
    private static final int DEF_FRAME_RADIUS = 115;
    private static final int DEF_SIDE_PADDING = 16;

    // Thong so doc tu Settings.System (chinh truc tiep bang nhan giu thanh tieu de hoac zb_config.sh)
    private static volatile int cfgTopMargin = DEF_TOP_MARGIN;
    private static volatile int cfgGap = DEF_GAP;
    private static volatile int cfgBottomMargin = DEF_BOTTOM_MARGIN;
    private static volatile float cfgIconRadius = DEF_ICON_RADIUS;
    private static volatile float cfgFrameRadius = DEF_FRAME_RADIUS;
    private static volatile int cfgTopBarHeight = DEF_TOP_BAR;
    private static volatile int cfgSidePadding = DEF_SIDE_PADDING;

    private static volatile boolean sysSettingsInit = false;
    private static volatile boolean zaloSettingsInit = false;
    private static volatile int lastBubbleIconHeight = 168;
    private static volatile int lastLandscapeChatTop = -1;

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
    private static final Map<View, Integer> zaloActionBarOrient =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Integer> zaloPaddedViewOrigTop =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Integer> zaloPaddedViewOrient =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile WeakReference<View> lastZaloBubbleDecor = new WeakReference<>(null);
    private static volatile WeakReference<View> lastZaloActionBar = new WeakReference<>(null);
    private static volatile WeakReference<Dialog> activeConfigDialogRef = new WeakReference<>(null);

    // Trang thai nhan giu thanh tieu de (chay tren UI thread cua Zalo)
    private static Runnable pendingLongPress = null;
    private static float lpDownX = 0f;
    private static float lpDownY = 0f;
    private static float lpDownLocalY = 0f;
    private static boolean lpTriggered = false;
    private static boolean lpDispatchingCancel = false;

    private static final Set<String> loggedOnce = Collections.newSetFromMap(new ConcurrentHashMap<>());

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (PKG_SYSTEMUI.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "v5.4: Nap thanh cong vao SystemUI (chi ap dung cho Bubble)");
            hookSystemUI(lpparam.classLoader);
        } else if (PKG_ZALO.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "v5.4: Nap thanh cong vao Zalo (ho tro bang chinh nhan giu)");
            hookZaloBubble(lpparam.classLoader);
        }
    }

    // ==================== DOC & GHI THONG SO TRONG SYSTEMUI ====================

    private void ensureSystemSettings(Context rawCtx) {
        if (rawCtx == null || sysSettingsInit) return;
        final Context ctx = rawCtx.getApplicationContext() != null ? rawCtx.getApplicationContext() : rawCtx;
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

                registerConfigReceiverInSystemUI(ctx, cr);
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Loi Settings SystemUI: " + t.getMessage());
            }
        }
    }

    private void registerConfigReceiverInSystemUI(Context ctx, final ContentResolver cr) {
        try {
            IntentFilter filter = new IntentFilter(ACTION_UPDATE_CONFIG);
            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null || !ACTION_UPDATE_CONFIG.equals(intent.getAction())) return;
                    try {
                        int nTop = clampInt(intent.getIntExtra("zb_top_margin", cfgTopMargin), -180, 150);
                        int nGap = clampInt(intent.getIntExtra("zb_gap", cfgGap), -120, 150);
                        int nBar = clampInt(intent.getIntExtra("zb_top_bar", cfgTopBarHeight), 0, 150);
                        int nBot = clampInt(intent.getIntExtra("zb_bottom_margin", cfgBottomMargin), 0, 260);
                        int nIcon = clampInt(intent.getIntExtra("zb_icon_radius", (int) cfgIconRadius), 0, 120);
                        int nFrame = clampInt(intent.getIntExtra("zb_frame_radius", (int) cfgFrameRadius), 0, 200);
                        int nPad = clampInt(intent.getIntExtra("zb_side_padding", cfgSidePadding), 0, 100);

                        cfgTopMargin = nTop;
                        cfgGap = nGap;
                        cfgTopBarHeight = nBar;
                        cfgBottomMargin = nBot;
                        cfgIconRadius = nIcon;
                        cfgFrameRadius = nFrame;
                        cfgSidePadding = nPad;

                        putKeySafe(cr, "zb_top_margin", nTop);
                        putKeySafe(cr, "zb_gap", nGap);
                        putKeySafe(cr, "zb_top_bar", nBar);
                        putKeySafe(cr, "zb_bottom_margin", nBot);
                        putKeySafe(cr, "zb_icon_radius", nIcon);
                        putKeySafe(cr, "zb_frame_radius", nFrame);
                        putKeySafe(cr, "zb_side_padding", nPad);

                        XposedBridge.log(TAG + "v5.4 SystemUI da luu tu bang chinh: top=" + nTop
                                + ", gap=" + nGap + ", topBar=" + nBar + ", bot=" + nBot
                                + ", iconR=" + nIcon + ", frameR=" + nFrame + ", pad=" + nPad);
                        refreshLiveSystemUIViews();
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + "Loi nhan broadcast cau hinh: " + t.getMessage());
                    }
                }
            };
            // Dung co 2 (Context.RECEIVER_EXPORTED) de tuong thich Android 13-17 ma khong phu thuoc compileSdk
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(receiver, filter, 2);
            } else {
                ctx.registerReceiver(receiver, filter);
            }
            XposedBridge.log(TAG + "v5.4: Da mo kenh nhan cau hinh truc tiep trong SystemUI");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi dang ky BroadcastReceiver SystemUI: " + t.getMessage());
        }
    }

    private void initKey(ContentResolver cr, String k, int def) {
        try {
            if (Settings.System.getString(cr, k) == null) Settings.System.putInt(cr, k, def);
        } catch (Throwable ignored) {}
    }

    private void putKeySafe(ContentResolver cr, String k, int val) {
        try {
            Settings.System.putInt(cr, k, val);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi ghi Settings.System [" + k + "]: " + t.getMessage());
        }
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
                XposedBridge.log(TAG + "v5.4 Config: top=" + cfgTopMargin + ", gap=" + cfgGap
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
                    try { XposedHelpers.callMethod(stackObj, "updateExpandedView"); } catch (Throwable ignored) {}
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

    private boolean isLandscape(Object posObj) {
        if (posObj != null) {
            try {
                Object res = XposedHelpers.callMethod(posObj, "isLandscape");
                if (res instanceof Boolean) return (Boolean) res;
            } catch (Throwable ignored) {}
            try {
                Object rObj = XposedHelpers.getObjectField(posObj, "mScreenRect");
                if (rObj instanceof Rect) {
                    Rect r = (Rect) rObj;
                    if (r.width() > 0 && r.height() > 0) return r.width() > r.height();
                }
            } catch (Throwable ignored) {}
        }
        try {
            Configuration cfg = Resources.getSystem().getConfiguration();
            if (cfg != null && cfg.orientation != Configuration.ORIENTATION_UNDEFINED) {
                return cfg.orientation == Configuration.ORIENTATION_LANDSCAPE;
            }
        } catch (Throwable ignored) {}
        DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
        return dm.widthPixels > dm.heightPixels;
    }

    private int getScreenH(Object posObj, boolean landscape) {
        if (posObj != null) {
            try {
                Object rObj = XposedHelpers.getObjectField(posObj, "mScreenRect");
                if (rObj instanceof Rect) {
                    Rect r = (Rect) rObj;
                    if (r.height() > 0) return r.height();
                }
            } catch (Throwable ignored) {}
        }
        DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
        return landscape
                ? Math.min(dm.widthPixels, dm.heightPixels)
                : Math.max(dm.widthPixels, dm.heightPixels);
    }

    private Insets getPositionerInsets(Object posObj) {
        if (posObj == null) return null;
        try {
            Object ins = XposedHelpers.getObjectField(posObj, "mInsets");
            if (ins instanceof Insets) return (Insets) ins;
        } catch (Throwable ignored) {}
        return null;
    }

    private int computeLandscapeChatTop(Object posObj, int origY) {
        Insets ins = getPositionerInsets(posObj);
        int topInset = (ins != null && ins.top > 0) ? ins.top : 0;
        int preferredTop = Math.max(16, Math.min(topInset, 72) + 12);
        if (origY > 0) {
            return Math.min(origY, preferredTop);
        }
        return preferredTop;
    }

    private int computeLandscapeBottomMargin(Object posObj) {
        Insets ins = getPositionerInsets(posObj);
        int navBottom = (ins != null && ins.bottom > 0) ? ins.bottom : 0;
        int landBot = Math.min(Math.max(0, cfgBottomMargin), 44);
        if (navBottom > 0 && landBot < Math.min(navBottom, 40)) {
            landBot = Math.min(navBottom, 40);
        }
        return landBot;
    }

    // ==================== HOOK SYSTEMUI (CHI BUBBLE) ====================

    private void hookSystemUI(ClassLoader cl) {
        // 1. BubblePositioner: Tinh toa do chuan cho ca man hinh doc va man hinh ngang
        try {
            Class<?> posCls = XposedHelpers.findClassIfExists("com.android.wm.shell.bubbles.BubblePositioner", cl);
            if (posCls != null) {
                XposedBridge.hookAllMethods(posCls, "getExpandedBubbleXY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        // O man hinh ngang cac icon xep thanh cot doc ben canh -> giu nguyen toa do Y goc de khong chong len nhau
                        if (isLandscape(p.thisObject)) return;
                        if (p.getResult() instanceof PointF) {
                            ((PointF) p.getResult()).y = computeTargetIconTop();
                        }
                    }
                });

                XposedBridge.hookAllMethods(posCls, "getExpandedViewY", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        Object r = p.getResult();
                        int origY = 0;
                        if (r instanceof Float) origY = Math.round((Float) r);
                        else if (r instanceof Integer) origY = (Integer) r;

                        int targetY;
                        if (isLandscape(p.thisObject)) {
                            targetY = computeLandscapeChatTop(p.thisObject, origY);
                            lastLandscapeChatTop = targetY;
                        } else {
                            targetY = computeTargetChatTop();
                        }

                        if (r instanceof Float) p.setResult((float) targetY);
                        else if (r instanceof Integer) p.setResult(targetY);
                    }
                });

                XC_MethodHook hHook = new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        boolean land = isLandscape(p.thisObject);
                        int screenH = getScreenH(p.thisObject, land);
                        int maxH;
                        if (land) {
                            int chatTop = (lastLandscapeChatTop >= 0 && lastLandscapeChatTop < screenH / 3)
                                    ? lastLandscapeChatTop
                                    : computeLandscapeChatTop(p.thisObject, 0);
                            int landBot = computeLandscapeBottomMargin(p.thisObject);
                            maxH = Math.max(360, screenH - chatTop - landBot);
                            if (loggedOnce.add("land_layout:" + screenH + ":" + chatTop + ":" + maxH)) {
                                XposedBridge.log(TAG + "v5.4 Landscape: screenH=" + screenH
                                        + ", chatTop=" + chatTop + ", bot=" + landBot + ", maxH=" + maxH);
                            }
                        } else {
                            int chatTop = computeTargetChatTop();
                            maxH = Math.max(800, screenH - chatTop - cfgBottomMargin);
                        }
                        if (p.getResult() instanceof Float) p.setResult((float) maxH);
                        else if (p.getResult() instanceof Integer) p.setResult(maxH);
                    }
                };
                XposedBridge.hookAllMethods(posCls, "getExpandedViewHeight", hHook);
                XposedBridge.hookAllMethods(posCls, "getMaxExpandedViewHeight", hHook);

                XposedBridge.hookAllMethods(posCls, "getExpandedViewContainerPadding", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        // O man hinh ngang giu nguyen le trai/phai goc de tranh de len cot icon doc va camera duc lo
                        if (isLandscape(p.thisObject)) return;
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

        // 2. BubbleStackView: Bo tron icon & giu translationY=0 cho mBubbleContainer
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

        // 3. BadgedImageView: Hook dung lop khai bao draw() de cat goc + do chieu cao icon that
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

        // 5. Cac lop dung chung (TaskView, SurfaceControl, WCT): CHI chay cho Bubble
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
            Object cont = XposedHelpers.getObjectField(stackObj, "mBubbleContainer");
            if (cont instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) cont;
                if (vg.getTranslationY() != 0f) {
                    vg.setTranslationY(0f);
                }
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View ch = vg.getChildAt(i);
                    if (ch != null && ch.getVisibility() == View.VISIBLE && ch.getHeight() > 60 && ch.getHeight() < 240) {
                        lastBubbleIconHeight = ch.getHeight();
                    }
                    roundIconDeep(ch, 0);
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

        if (decorCls != null) {
            try {
                Method dispatchMethod = findDeclaredMethodUp(decorCls, "dispatchApplyWindowInsets", WindowInsets.class);
                if (dispatchMethod != null) {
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

                            if (cfgTopBarHeight < 0) return;

                            WindowInsets in = (WindowInsets) p.args[0];
                            Insets sb = in.getInsets(WindowInsets.Type.statusBars());
                            Insets cap = in.getInsets(WindowInsets.Type.captionBar());
                            Insets sbIgn = in.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars());
                            Insets capIgn = in.getInsetsIgnoringVisibility(WindowInsets.Type.captionBar());
                            @SuppressWarnings("deprecation")
                            int sysTop = in.getSystemWindowInsetTop();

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

            // Bat nhan giu 550ms tren vung thanh tieu de (0..76dp tu mep tren) qua DecorView.dispatchTouchEvent
            // Hoat dong doc lap voi ten class header cua Zalo va khong bi le thuoc ActionBar
            try {
                Method decorTouchMethod = findDeclaredMethodUp(decorCls, "dispatchTouchEvent", MotionEvent.class);
                if (decorTouchMethod != null) {
                    XposedBridge.log(TAG + "v5.4: Da hook " + decorTouchMethod.getDeclaringClass().getSimpleName()
                            + ".dispatchTouchEvent cho vung tieu de");
                    XposedBridge.hookMethod(decorTouchMethod, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            if (lpDispatchingCancel) return;
                            if (!decorCls.isInstance(p.thisObject)) return;
                            if (p.args == null || p.args.length == 0 || !(p.args[0] instanceof MotionEvent)) return;

                            final View decor = (View) p.thisObject;
                            final Activity act = resolveActivityFromDecor(decor);
                            if (act == null || !isActivityBubble(act)) return;

                            // Chi xu ly cua so chinh cua ZaloBubbleActivity (bo qua Dialog / Popup)
                            Window win = act.getWindow();
                            if (win == null || win.peekDecorView() != decor) return;

                            MotionEvent ev = (MotionEvent) p.args[0];
                            int action = ev.getActionMasked();
                            int headerZonePx = Math.max(200, cfgTopBarHeight + dp(act, 56));

                            if (action == MotionEvent.ACTION_DOWN) {
                                cancelLongPress(decor);
                                lpTriggered = false;
                                float localY = ev.getY();
                                if (localY >= 0f && localY <= headerZonePx) {
                                    lpDownX = ev.getRawX();
                                    lpDownY = ev.getRawY();
                                    lpDownLocalY = localY;
                                    pendingLongPress = new Runnable() {
                                        @Override
                                        public void run() {
                                            pendingLongPress = null;
                                            if (!decor.isAttachedToWindow() || act.isFinishing() || act.isDestroyed()) return;
                                            lpTriggered = true;
                                            XposedBridge.log(TAG + "v5.4: Kich hoat bang chinh (localY="
                                                    + (int) lpDownLocalY + "px / zone=" + headerZonePx + "px)");
                                            try {
                                                decor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                                            } catch (Throwable ignored) {}
                                            // Huy ngay trang thai nhan cua Zalo de khong bat nham tab thong tin nhom/nguoi chat
                                            try {
                                                long now = android.os.SystemClock.uptimeMillis();
                                                MotionEvent cancelEv = MotionEvent.obtain(now, now,
                                                        MotionEvent.ACTION_CANCEL, lpDownX, lpDownY, 0);
                                                lpDispatchingCancel = true;
                                                try {
                                                    decor.dispatchTouchEvent(cancelEv);
                                                } finally {
                                                    lpDispatchingCancel = false;
                                                    cancelEv.recycle();
                                                }
                                            } catch (Throwable ignored) {}
                                            showBubbleConfigDialog(act);
                                        }
                                    };
                                    decor.postDelayed(pendingLongPress, 550L);
                                }
                            } else if (action == MotionEvent.ACTION_MOVE) {
                                if (!lpTriggered && pendingLongPress != null) {
                                    float dx = ev.getRawX() - lpDownX;
                                    float dy = ev.getRawY() - lpDownY;
                                    if (dx * dx + dy * dy > 4096f) { // > 64px (~21dp) chong rung tay
                                        cancelLongPress(decor);
                                    }
                                }
                            } else if (action == MotionEvent.ACTION_UP) {
                                cancelLongPress(decor);
                                if (lpTriggered) {
                                    lpTriggered = false;
                                    ev.setAction(MotionEvent.ACTION_CANCEL);
                                }
                            } else if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
                                cancelLongPress(decor);
                                lpTriggered = false;
                            }
                        }
                    });
                }
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Loi hook DecorView.dispatchTouchEvent Zalo: " + t.getMessage());
            }
        }

        // Hook com.zing.zalo.zview.actionbar.ActionBar:
        // (1) Nen khoang dem phia tren trong ZaloBubbleActivity
        // (2) Bat thao tac nhan giu 0.6s tren thanh tieu de de mo bang tinh chinh thanh truot
        try {
            final Class<?> abCls = XposedHelpers.findClassIfExists("com.zing.zalo.zview.actionbar.ActionBar", cl);
            if (abCls != null) {
                XposedBridge.hookAllMethods(abCls, "onMeasure", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (cfgTopBarHeight < 0 || !(p.thisObject instanceof ViewGroup)) return;
                        ViewGroup ab = (ViewGroup) p.thisObject;
                        Activity act = resolveActivityFromView(ab);
                        if (act == null || !isActivityBubble(act)) return;

                        ensureZaloSettings(act);
                        lastZaloActionBar = new WeakReference<>(ab);

                        int curOrient = ab.getResources().getConfiguration().orientation;
                        Integer prevOrient = zaloActionBarOrient.get(ab);
                        if (prevOrient == null || prevOrient != curOrient) {
                            zaloActionBarOrient.put(ab, curOrient);
                            zaloActionBarOrigTop.remove(ab);
                        }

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

                        int curOrient = ab.getResources().getConfiguration().orientation;
                        Integer prevOrient = zaloActionBarOrient.get(ab);
                        if (prevOrient == null || prevOrient != curOrient) {
                            zaloActionBarOrient.put(ab, curOrient);
                            zaloActionBarOrigTop.remove(ab);
                        }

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
                            if (minChildTop >= 60 && minChildTop <= 220) {
                                zaloActionBarOrigTop.put(ab, minChildTop);
                                storedOrig = minChildTop;
                                if (loggedOnce.add("z_ab_shrink:" + minChildTop)) {
                                    XposedBridge.log(TAG + "Zalo ActionBar Bubble: nen dem tren "
                                            + minChildTop + "px -> " + cfgTopBarHeight + "px");
                                }
                                ab.post(ab::requestLayout);
                            } else {
                                return;
                            }
                        }

                        int targetTop = Math.min(storedOrig, cfgTopBarHeight);
                        int shiftUp = minChildTop - targetTop;
                        if (shiftUp != 0) {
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

    private void cancelLongPress(View v) {
        if (pendingLongPress != null && v != null) {
            v.removeCallbacks(pendingLongPress);
        }
        pendingLongPress = null;
    }

    // ==================== BANG CHINH THANH TRUOT NGAY TREN BONG BONG ZALO ====================

    private static class SliderRow {
        final int min;
        final int max;
        final SeekBar seekBar;
        final TextView valueTv;
        int current;

        SliderRow(int min, int max, SeekBar seekBar, TextView valueTv, int initial) {
            this.min = min;
            this.max = max;
            this.seekBar = seekBar;
            this.valueTv = valueTv;
            setValue(initial);
        }

        void setValue(int v) {
            int clamped = Math.max(min, Math.min(max, v));
            this.current = clamped;
            if (seekBar.getProgress() != clamped - min) {
                seekBar.setProgress(clamped - min);
            }
            valueTv.setText(clamped + " px");
        }
    }

    private void showBubbleConfigDialog(final Activity act) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        try {
            Dialog prev = activeConfigDialogRef.get();
            if (prev != null && prev.isShowing()) return;

            final ContentResolver cr = act.getContentResolver();
            int curTop = readSysInt(cr, "zb_top_margin", DEF_TOP_MARGIN);
            int curGap = readSysInt(cr, "zb_gap", DEF_GAP);
            int curBar = readSysInt(cr, "zb_top_bar", DEF_TOP_BAR);
            int curBot = readSysInt(cr, "zb_bottom_margin", DEF_BOTTOM_MARGIN);
            int curIconR = readSysInt(cr, "zb_icon_radius", DEF_ICON_RADIUS);
            int curFrameR = readSysInt(cr, "zb_frame_radius", DEF_FRAME_RADIUS);
            int curPad = readSysInt(cr, "zb_side_padding", DEF_SIDE_PADDING);

            Dialog tmpDialog;
            try {
                tmpDialog = new Dialog(act, android.R.style.Theme_Material_Dialog_NoActionBar);
            } catch (Throwable ignored) {
                tmpDialog = new Dialog(act);
            }
            final Dialog dialog = tmpDialog;
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dialog.setCanceledOnTouchOutside(true);

            LinearLayout card = new LinearLayout(act);
            card.setOrientation(LinearLayout.VERTICAL);
            int p14 = dp(act, 14);
            card.setPadding(p14, p14, p14, p14);
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(Color.parseColor("#EE1C1E22"));
            cardBg.setCornerRadius(dp(act, 18));
            cardBg.setStroke(dp(act, 1), Color.parseColor("#33FFFFFF"));
            card.setBackground(cardBg);

            // Tieu de bang
            TextView titleTv = new TextView(act);
            titleTv.setText("Tinh ch\u1ec9nh Bong b\u00f3ng Zalo (v5.4)");
            titleTv.setTextColor(Color.WHITE);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            titleTv.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(titleTv);

            TextView subTv = new TextView(act);
            subTv.setText("K\u00e9o thanh tr\u01b0\u1ee3t ho\u1eb7c b\u1ea5m - / + t\u1eebng pixel");
            subTv.setTextColor(Color.parseColor("#9BA3B0"));
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            subTv.setPadding(0, dp(act, 2), 0, dp(act, 10));
            card.addView(subTv);

            // Vung cuon chua 7 thanh truot
            ScrollView scroll = new ScrollView(act);
            scroll.setVerticalScrollBarEnabled(true);
            LinearLayout list = new LinearLayout(act);
            list.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(list, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            final SliderRow rTop = addSliderRow(act, list, "V\u1ecb tr\u00ed h\u00e0ng icon (TOP_MARGIN)", -150, 100, curTop);
            final SliderRow rGap = addSliderRow(act, list, "Kho\u1ea3ng h\u1edf icon \u2194 khung (GAP)", -100, 100, curGap);
            final SliderRow rBar = addSliderRow(act, list, "\u0110\u1ec7m tr\u00ean ti\u00eau \u0111\u1ec1 / d\u1ea5u \u2022\u2022\u2022 (TOP_BAR)", 0, 120, curBar);
            final SliderRow rBot = addSliderRow(act, list, "\u0110\u1ec7m \u0111\u00e1y ch\u1ed1ng c\u1eaft \u00f4 nh\u1eadp (BOTTOM)", 0, 200, curBot);
            final SliderRow rIcon = addSliderRow(act, list, "Bo g\u00f3c 2 \u00f4 icon tr\u00ean (ICON_RADIUS)", 0, 100, curIconR);
            final SliderRow rFrame = addSliderRow(act, list, "Bo g\u00f3c khung chat (FRAME_RADIUS)", 0, 180, curFrameR);
            final SliderRow rPad = addSliderRow(act, list, "L\u1ec1 ngang 2 b\u00ean khung (SIDE_PADDING)", 0, 80, curPad);

            LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            card.addView(scroll, scrollLp);

            // Hang nut bam: Mac dinh | Dong | Ap dung
            LinearLayout btnRow = new LinearLayout(act);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setGravity(Gravity.CENTER_VERTICAL);
            btnRow.setPadding(0, dp(act, 10), 0, 0);

            TextView btnReset = makeDialogButton(act, "M\u1eb7c \u0111\u1ecbnh", "#2C3038", "#D8DEE9");
            TextView btnClose = makeDialogButton(act, "\u0110\u00f3ng", "#2C3038", "#D8DEE9");
            TextView btnApply = makeDialogButton(act, "\u00c1p d\u1ee5ng", "#2D7FF9", "#FFFFFF");

            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, dp(act, 38), 1f);
            bLp.setMargins(dp(act, 3), 0, dp(act, 3), 0);
            btnRow.addView(btnReset, bLp);
            btnRow.addView(btnClose, bLp);
            btnRow.addView(btnApply, bLp);
            card.addView(btnRow);

            btnReset.setOnClickListener(v -> {
                rTop.setValue(DEF_TOP_MARGIN);
                rGap.setValue(DEF_GAP);
                rBar.setValue(DEF_TOP_BAR);
                rBot.setValue(DEF_BOTTOM_MARGIN);
                rIcon.setValue(DEF_ICON_RADIUS);
                rFrame.setValue(DEF_FRAME_RADIUS);
                rPad.setValue(DEF_SIDE_PADDING);
                Toast.makeText(act, "\u0110\u00e3 n\u1ea1p m\u1ee9c m\u1eb7c \u0111\u1ecbnh (b\u1ea5m \u00c1p d\u1ee5ng \u0111\u1ec3 l\u01b0u)", Toast.LENGTH_SHORT).show();
            });

            btnClose.setOnClickListener(v -> dialog.dismiss());

            btnApply.setOnClickListener(v -> {
                int vTop = rTop.current;
                int vGap = rGap.current;
                int vBar = rBar.current;
                int vBot = rBot.current;
                int vIcon = rIcon.current;
                int vFrame = rFrame.current;
                int vPad = rPad.current;

                // Gui sang SystemUI de ghi xuong Settings.System (khong can Root hay MT Manager)
                Intent intent = new Intent(ACTION_UPDATE_CONFIG);
                intent.setPackage(PKG_SYSTEMUI);
                intent.putExtra("zb_top_margin", vTop);
                intent.putExtra("zb_gap", vGap);
                intent.putExtra("zb_top_bar", vBar);
                intent.putExtra("zb_bottom_margin", vBot);
                intent.putExtra("zb_icon_radius", vIcon);
                intent.putExtra("zb_frame_radius", vFrame);
                intent.putExtra("zb_side_padding", vPad);
                act.sendBroadcast(intent);

                // Cap nhat ngay phan topBar trong chinh Zalo Bubble
                cfgTopBarHeight = vBar;
                refreshLiveZaloBubble();

                Toast.makeText(act, "\u0110\u00e3 l\u01b0u c\u1ea5u h\u00ecnh! Thu g\u1ecdn & m\u1edf l\u1ea1i bong b\u00f3ng \u0111\u1ec3 \u00e1p \u0111\u1ee7.", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            });

            dialog.setContentView(card);
            Window win = dialog.getWindow();
            if (win != null) {
                win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                WindowManager.LayoutParams lp = win.getAttributes();
                DisplayMetrics dm = act.getResources().getDisplayMetrics();
                int bubbleW = act.getWindow().getDecorView().getWidth();
                int bubbleH = act.getWindow().getDecorView().getHeight();
                int maxCardW = dp(act, 420);
                int availW = (bubbleW > 300) ? Math.min(bubbleW, dm.widthPixels) : dm.widthPixels;
                int availH = (bubbleH > 300) ? Math.min(bubbleH, dm.heightPixels) : dm.heightPixels;
                lp.width = Math.min((int) (availW * 0.92f), maxCardW);
                lp.height = Math.max(dp(act, 260), (int) (availH * 0.86f));
                lp.dimAmount = 0.35f;
                win.setAttributes(lp);
            }

            activeConfigDialogRef = new WeakReference<>(dialog);
            dialog.show();
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Loi mo bang chinh Zalo Bubble: " + t.getMessage());
        }
    }

    private SliderRow addSliderRow(Context ctx, LinearLayout parent, String label, final int min, final int max, int initial) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(ctx, 4), 0, dp(ctx, 6));

        // Hang tren: Ten thong so + gia tri px
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView labelTv = new TextView(ctx);
        labelTv.setText(label);
        labelTv.setTextColor(Color.parseColor("#E5E9F0"));
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        header.addView(labelTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView valueTv = new TextView(ctx);
        valueTv.setTextColor(Color.parseColor("#64B5F6"));
        valueTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        valueTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        header.addView(valueTv);
        box.addView(header);

        // Hang duoi: Nut (-) | SeekBar | Nut (+)
        LinearLayout ctrl = new LinearLayout(ctx);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER_VERTICAL);
        ctrl.setPadding(0, dp(ctx, 3), 0, 0);

        TextView minusBtn = makeStepButton(ctx, "-");
        SeekBar sb = new SeekBar(ctx);
        sb.setMax(max - min);
        TextView plusBtn = makeStepButton(ctx, "+");

        final SliderRow row = new SliderRow(min, max, sb, valueTv, initial);

        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int val = min + progress;
                row.current = val;
                valueTv.setText(val + " px");
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        minusBtn.setOnClickListener(v -> row.setValue(row.current - 1));
        plusBtn.setOnClickListener(v -> row.setValue(row.current + 1));

        int stepSize = dp(ctx, 30);
        ctrl.addView(minusBtn, new LinearLayout.LayoutParams(stepSize, stepSize));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sbLp.setMargins(dp(ctx, 4), 0, dp(ctx, 4), 0);
        ctrl.addView(sb, sbLp);
        ctrl.addView(plusBtn, new LinearLayout.LayoutParams(stepSize, stepSize));

        box.addView(ctrl);
        parent.addView(box);
        return row;
    }

    private TextView makeStepButton(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#2E3440"));
        bg.setCornerRadius(dp(ctx, 8));
        tv.setBackground(bg);
        return tv;
    }

    private TextView makeDialogButton(Context ctx, String text, String bgHex, String textHex) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.parseColor(textHex));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(ctx, 10));
        tv.setBackground(bg);
        return tv;
    }

    private int dp(Context ctx, int val) {
        return Math.round(val * ctx.getResources().getDisplayMetrics().density);
    }

    private int readSysInt(ContentResolver cr, String key, int def) {
        try {
            return Settings.System.getInt(cr, key, def);
        } catch (Throwable ignored) {
            return def;
        }
    }

    private int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    // ==================== TIEN ICH XU LY VIEW & CONTEXT ====================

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
                int curOrient = c.getResources().getConfiguration().orientation;
                Integer prevPadOrient = zaloPaddedViewOrient.get(c);
                if (prevPadOrient == null || prevPadOrient != curOrient) {
                    zaloPaddedViewOrient.put(c, curOrient);
                    zaloPaddedViewOrigTop.remove(c);
                }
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
                        }
                    }
                }
            }

            if (c instanceof ViewGroup) {
                compactTopWalk((ViewGroup) c, decorLocY, depth + 1);
            }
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

    private int getStatusBarH() {
        try {
            int id = Resources.getSystem().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) return Resources.getSystem().getDimensionPixelSize(id);
        } catch (Throwable ignored) {}
        return 144;
    }
}
