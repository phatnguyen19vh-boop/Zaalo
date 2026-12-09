#!/system/bin/sh
export PATH="/data/adb/ap/bin:/system/bin:/system/xbin:/vendor/bin:$PATH"

# Tu dong xin quyen Root khi chay trong MT Manager (khong can nho tick Root)
if [ "$(id -u)" != "0" ]; then
  if [ "$1" = "--as-root" ]; then
    echo "LOI: Da goi su nhung van chua co Root (UID=$(id -u))."
    echo "Kiem tra lai quyen Superuser cua MT Manager trong APatch."
    exit 1
  fi
  exec su -c "/system/bin/sh '$0' --as-root"
fi

# ============================================================
# CAU HINH ZALO BUBBLE MOD (v5.1) - CHINH BANG MT MANAGER
# Cach dung:
#   1. Sua cac con so ben duoi -> bam Luu
#   2. Cham vao file nay -> chon "Thuc thi" (Execute)
#   3. Dong & mo lai bong bong Zalo de xem ket qua ngay
# ============================================================

# 1. Khoang cach tu thanh trang thai toi mep tren 2 icon (px, cho phep so am)
TOP_MARGIN=-80

# 2. Khoang ho giua day 2 icon va mep tren khung chat (px, cho phep so am)
GAP=-25

# 3. Do day vung xam phia tren tieu de chat Zalo (px, nen de 40-48 tranh de dau ...)
TOP_BAR=44

# 4. Khoang dem o day man hinh chong cat thanh go chu (px)
BOTTOM_MARGIN=65

# 5. Bo goc 2 o icon phia tren (avatar Zalo + nut +) (px)
ICON_RADIUS=42

# 6. Bo goc 4 canh khung bong bong chat (px, tang giam tu do)
FRAME_RADIUS=115

# 7. Le ngang 2 ben khung bong bong chat (px)
SIDE_PADDING=16

# --- KHONG CAN SUA PHAN DUOI NAY ---
ERR=0
/system/bin/settings put system zb_top_margin "$TOP_MARGIN" || ERR=1
/system/bin/settings put system zb_gap "$GAP" || ERR=1
/system/bin/settings put system zb_top_bar "$TOP_BAR" || ERR=1
/system/bin/settings put system zb_bottom_margin "$BOTTOM_MARGIN" || ERR=1
/system/bin/settings put system zb_icon_radius "$ICON_RADIUS" || ERR=1
/system/bin/settings put system zb_frame_radius "$FRAME_RADIUS" || ERR=1
/system/bin/settings put system zb_side_padding "$SIDE_PADDING" || ERR=1

if [ "$ERR" -ne 0 ]; then
  echo "LOI: Ghi thong so that bai (UID=$(id -u)). Hay bat tick Root trong MT Manager."
  exit 1
fi

echo "Da cap nhat thong so ZaloBubbleMod (v5.1) thanh cong! (UID=$(id -u))"
echo "Kiem tra gia tri thuc te trong he thong:"
echo "  zb_top_margin    = $(/system/bin/settings get system zb_top_margin)"
echo "  zb_gap           = $(/system/bin/settings get system zb_gap)"
echo "  zb_top_bar       = $(/system/bin/settings get system zb_top_bar)"
echo "  zb_bottom_margin = $(/system/bin/settings get system zb_bottom_margin)"
echo "  zb_icon_radius   = $(/system/bin/settings get system zb_icon_radius)"
echo "  zb_frame_radius  = $(/system/bin/settings get system zb_frame_radius)"
echo "  zb_side_padding  = $(/system/bin/settings get system zb_side_padding)"
