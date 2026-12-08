# ZaloBubbleMod (LSPosed / Vector Module)

Module Xposed can thiep 2 tang de mo rong khung bong bong chat Zalo tren HyperOS (Android 14 - 17):
1. **Tang Zalo (`com.zing.zalo`)**: Ep `Notification.BubbleMetadata.Builder` khai bao `desiredHeight` lon hon (mac dinh 900dp).
2. **Tang SystemUI (`com.android.systemui`)**: Hook `BubblePositioner` de tang `getExpandedViewHeight`, `getMaxExpandedViewHeight`, giam le ngang `getExpandedViewContainerPadding` va chinh bo goc `mCornerRadius` trong `BubbleExpandedView`.

## 1. Tuy chinh thong so
Mo file `app/src/main/java/com/phat/zalobubble/HookConfig.java` de chinh:
- `ZALO_DESIRED_HEIGHT_DP`: Chieu cao Zalo yeu cau (dp).
- `HEIGHT_SCALE`: He so phong to chieu cao trong SystemUI (mac dinh `1.25f`).
- `MAX_SCREEN_HEIGHT_RATIO`: Tran chieu cao toi da theo ty le man hinh (mac dinh `0.85f`).
- `OVERRIDE_SIDE_PADDING_PX`: Le ngang 2 ben (px, dat `-1` de giu mac dinh).
- `OVERRIDE_CORNER_RADIUS_PX`: Bo goc (px, dat `-1f` de giu mac dinh).

## 2. Cach build ra file .APK nhanh (khong can cai Android Studio)
1. Tao 1 repo moi tren GitHub (de Private cung duoc).
2. Giai nen file `.zip` nay va upload toan bo thu muc len nhanh `main` cua repo.
3. Vao tab **Actions** tren GitHub -> chon workflow **Build ZaloBubbleMod APK** -> bam **Run workflow** (hoac doi no tu chay).
4. Sau khoang 1-2 phut, tai file `ZaloBubbleMod-debug-apk` o muc **Artifacts**, giai nen lay file `.apk` cai vao dien thoai.

## 3. Kich hoat tren Vector (LSPosed)
1. Cai file `.apk` vua build.
2. Mo **Vector / LSPosed** -> bat module **Zalo Bubble Mod**.
3. Tich chon Scope: **System UI (`com.android.systemui`)** va **Zalo (`com.zing.zalo`)**.
4. Force stop Zalo va khoi dong lai SystemUI (hoac Reboot may).
5. Xem tab **Logs** trong Vector voi tu khoa `[ZaloBubbleMod]` de kiem tra hook da an chua.
