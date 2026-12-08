package com.phat.zalobubble;

/**
 * Cau hinh kich thuoc khung bong bong chat (chinh tai day truoc khi build)
 */
public final class HookConfig {
    // Bat/tat log debug trong LSPosed / Vector
    public static final boolean DEBUG = true;

    // Chieu cao mong muon ep cho Zalo BubbleMetadata (don vi: dp)
    // Mac dinh Zalo thuong de kha thap (~450-550dp). De 850-1000dp de gian toi da.
    public static final int ZALO_DESIRED_HEIGHT_DP = 900;

    // Ty le phong to chieu cao trong SystemUI BubblePositioner (1.0f = mac dinh, 1.25f = to hon 25%)
    public static final float HEIGHT_SCALE = 1.25f;

    // Gioi han chieu cao toi da theo ty le man hinh (0.85f = toi da 85% chieu cao man hinh)
    public static final float MAX_SCREEN_HEIGHT_RATIO = 0.85f;

    // Giam le ngang (padding) cua khung bong bong (don vi: px, dat 0 de sat vien hon, -1 de giu mac dinh)
    public static final int OVERRIDE_SIDE_PADDING_PX = 16;

    // Bo goc khung bong bong (don vi: px, dat -1f de giu mac dinh cua HyperOS)
    public static final float OVERRIDE_CORNER_RADIUS_PX = 56f;

    private HookConfig() {}
}
