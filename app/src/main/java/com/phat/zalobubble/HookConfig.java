package com.phat.zalobubble;

/**
 * Cau hinh kich thuoc, vi tri va bo goc khung bong bong chat (v2)
 * Luu y: Man hinh K90 Pro Max (~1200x2608, density ~3.0) => 1dp ~ 3px.
 */
public final class HookConfig {
    // Bat/tat log debug trong Vector (LSPosed)
    public static final boolean DEBUG = true;

    // 1. CHIEU CAO KHUNG CHAT
    // Chieu cao ep cho Zalo BubbleMetadata (dp).
    public static final int ZALO_DESIRED_HEIGHT_DP = 820;

    // Ty le phong to chieu cao trong SystemUI (1.0f = giu nguyen sau khi Zalo da doi 820dp)
    public static final float HEIGHT_SCALE = 1.05f;

    // Gioi han chieu cao toi da theo ty le man hinh (0.80f = 80%, chua khoang tho o day)
    public static final float MAX_SCREEN_HEIGHT_RATIO = 0.80f;

    // 2. KEO KHUNG LEN TREN (Giam khoang trong phia tren)
    // Dich khung chat len tren bao nhieu px (so duong = keo len tren, vd: 75px ~ 25dp)
    public static final int SHIFT_UP_Y_PX = 75;

    // Giam chieu cao mui ten/khoang ho phia tren khung (px, dat -1 de giu mac dinh)
    public static final int OVERRIDE_POINTER_HEIGHT_PX = 8;

    // 3. GIAM DO DAY VIEN PHIA TREN (Thanh mau xam co dau 3 cham ...)
    // Bat tinh nang thu mong thanh tieu de/handle phia tren khung bong bong
    public static final boolean SHRINK_TOP_BAR = true;
    // Chieu cao mong muon cua thanh vien tren (px, vd: 54px ~ 18dp, mac dinh thuong ~110-140px)
    public static final int TOP_BAR_HEIGHT_PX = 54;

    // 4. LE NGANG & DEM DAY
    // Le ngang 2 ben (px, dat 20px cho dep khi bo tron, -1 de giu mac dinh)
    public static final int OVERRIDE_SIDE_PADDING_PX = 20;

    // 5. BO TRON KHUNG (Tu hinh vuong thanh hoi tron mem mai)
    // Ban kinh bo goc tinh bang px (72f ~ 24dp; muon tron hon tang len 84f-96f; -1f de giu mac dinh)
    public static final float OVERRIDE_CORNER_RADIUS_PX = 72f;

    private HookConfig() {}
}
