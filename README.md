# Zalo Bubble Mod (LSPosed / Vector)

Module Xposed tối ưu giao diện **bong bóng chat (Bubbles)** cho Zalo trên **Xiaomi HyperOS 4 (Android 17)**, hỗ trợ tinh chỉnh độc lập cả **màn hình dọc** và **màn hình ngang**, giúp kéo gọn vị trí hiển thị, thu mỏng thanh đệm phía trên, bo góc đồng bộ và bảo toàn thanh nhập liệu ở đáy mà không ảnh hưởng tới các ứng dụng khác.

## Tính năng chính

* **Tách biệt hoàn toàn cấu hình Màn dọc & Màn ngang (v5.6):** Quản lý độc lập 7 thông số cho màn dọc (`zb_*`) và 8 thông số cho màn ngang (`zb_l_*`), tự động nhận diện hướng xoay màn hình để áp dụng bố cục chuẩn xác, tránh cắt mép cột icon hay tụt mất ô nhập liệu khi chơi game/xem video.
* **Bảng điều khiển 2 chế độ tích hợp sẵn:** Nhấn giữ thanh tiêu đề bong bóng Zalo để mở bảng chỉnh trực tiếp:
  * Tự động mở đúng tab **Màn dọc (7)** hoặc **Màn ngang (8)** theo hướng cầm máy, tự chuyển sang bố cục lưới 2 cột khi xoay ngang.
  * Có thanh chuyển tab qua lại tự do, nút `-` / `+` chỉnh từng 1px và nút **Mặc định** cô lập riêng cho từng tab.
  * Tự động gửi Broadcast nội bộ sang `SystemUI` lưu xuống hệ thống mà không cần Root cho module hay MT Manager.
* **Thu mỏng thanh xám `•••` phía trên:** Nén vùng đệm `WindowInsets` và `ActionBar` bên trong `ZaloBubbleActivity` (tự động tính lại khi xoay màn hình) để tiêu đề chat sát lên dưới dấu `•••`.
* **Bo góc tự do & bảo toàn ô nhập liệu:** Tùy chỉnh bo tròn riêng cho icon phía trên/bên cạnh và 4 cạnh khung chat; chừa khoảng đệm đáy hợp lý để không bị cắt mất thanh gõ chữ.
* **Cô lập an toàn:**
  * Chỉ áp dụng cho hệ thống **Bubble**, không rò rỉ sang cửa sổ nổi (Freeform), PiP hay chia đôi màn hình.
  * Chỉ tác động lên `ZaloBubbleActivity` (`isLaunchedFromBubble()`), giữ nguyên giao diện Zalo toàn màn hình.
  * Không mở rộng Scope sang ứng dụng ngân hàng, VNeID hay ứng dụng khác.
* **Hỗ trợ song song script `zb_config.sh`:** Chỉnh nhanh toàn bộ 15 thông số bằng MT Manager (tự động xin quyền `su` qua APatch).

## Yêu cầu hệ thống

* Thiết bị đã **Root** (APatch / KernelSU / Magisk) và cài **Zygisk + LSPosed (Vector)**.
* Kiểm thử thực tế trên: **Xiaomi (RYUOS) – HyperOS 4 (Android 17)**.
* *Lưu ý:* Không hỗ trợ đầy đủ trên máy chưa Root vì cần can thiệp tiến trình `SystemUI`.

## Hướng dẫn cài đặt

1. Tải file `.apk` mới nhất từ mục **Releases** (hoặc **Actions → Artifacts**) và cài đặt lên máy.
2. Mở **Vector (LSPosed)** → vào **Zalo Bubble Mod** → bật công tắc module.
3. Trong phần **Scope (Phạm vi)**, chỉ tick đúng 2 tiến trình:
   * **System UI** (`com.android.systemui`)
   * **Zalo** (`com.zing.zalo`)
4. **Buộc dừng (Force Stop)** ứng dụng Zalo, sau đó **khởi động lại máy 1 lần**.

## Hướng dẫn sử dụng & Tinh chỉnh

### Cách 1: Chỉnh trực tiếp ngay trên bong bóng Zalo (Khuyên dùng)

1. Mở một bong bóng chat Zalo bất kỳ (ở màn dọc hoặc màn ngang).
2. **Nhấn giữ khoảng 0.6 giây** vào vùng thanh tiêu đề (dòng tên người/nhóm chat nằm ngay dưới dấu `•••`, tránh đặt ngón tay đè lên dấu `•••`).
3. Khi máy rung nhẹ và bảng **Tinh chỉnh Bong bóng Zalo (v5.6)** hiện ra, chọn tab **Màn dọc (7)** hoặc **Màn ngang (8)**, kéo thanh trượt hoặc bấm `-` / `+` để chỉnh từng pixel.
4. Bấm **Áp dụng** để lưu đồng thời cả 2 chế độ, sau đó thu gọn (hoặc kéo bong bóng xuống dấu **X**) rồi mở lại để áp dụng đầy đủ.

### Cách 2: Chỉnh bằng file `zb_config.sh` trong MT Manager

1. Lưu file `zb_config.sh` vào `/storage/emulated/0/zb_config.sh`.
2. Mở file bằng trình sửa văn bản của **MT Manager**, sửa các con số mong muốn rồi bấm **Lưu**.
3. Chạm vào file chọn **Thực thi (Execute)** (script tự động xin quyền Root qua APatch và in lại toàn bộ giá trị đã ghi).
4. Đóng và mở lại bong bóng Zalo để xem kết quả (không cần khởi động lại máy).

## Bộ 15 thông số mặc định (v5.6)

### 1. Chế độ Màn hình dọc (7 thông số)

| Thông số (`zb_config.sh`) | Key (`Settings.System`) | Mặc định | Ý nghĩa |
| :--- | :--- | :---: | :--- |
| `TOP_MARGIN` | `zb_top_margin` | `-40` | Khoảng cách từ thanh trạng thái tới mép trên hàng icon (px, cho phép âm) |
| `GAP` | `zb_gap` | `-35` | Khoảng hở giữa đáy hàng icon và mép trên khung chat (px, cho phép âm) |
| `TOP_BAR` | `zb_top_bar` | `44` | Độ dày vùng đệm phía trên tiêu đề chat / dưới dấu `•••` (px) |
| `BOTTOM_MARGIN` | `zb_bottom_margin` | `65` | Khoảng đệm đáy chống cắt thanh nhập liệu (px) |
| `ICON_RADIUS` | `zb_icon_radius` | `60` | Độ bo góc 2 ô icon phía trên: avatar Zalo & nút `+` (px) |
| `FRAME_RADIUS` | `zb_frame_radius` | `115` | Độ bo góc 4 cạnh khung bong bóng chat (px) |
| `SIDE_PADDING` | `zb_side_padding` | `16` | Lề ngang 2 bên khung chat (px) |

### 2. Chế độ Màn hình ngang (8 thông số)

| Thông số (`zb_config.sh`) | Key (`Settings.System`) | Mặc định | Ý nghĩa |
| :--- | :--- | :---: | :--- |
| `L_ICON_X` | `zb_l_icon_x` | `18` | Lề cạnh ngoài của cột icon dọc, tránh bị cắt mép màn hình (px) |
| `L_ICON_GAP` | `zb_l_icon_gap` | `220` | Lề phía cột icon giúp khung chat tách gọn khỏi cột icon dọc (px) |
| `L_OTHER_PAD` | `zb_l_other_pad` | `36` | Lề cạnh đối diện cột icon (px) |
| `L_TOP_MARGIN` | `zb_l_top_margin` | `36` | Lề mép trên khung chat khi xoay ngang (px) |
| `L_BOTTOM_MARGIN` | `zb_l_bottom_margin` | `36` | Lề mép đáy khung chat, bảo toàn ô nhập liệu khi xoay ngang (px) |
| `L_TOP_BAR` | `zb_l_top_bar` | `44` | Độ dày vùng đệm phía trên tiêu đề chat / dưới dấu `•••` khi xoay ngang (px) |
| `L_ICON_RADIUS` | `zb_l_icon_radius` | `60` | Độ bo góc các ô trong cột icon dọc (px) |
| `L_FRAME_RADIUS` | `zb_l_frame_radius` | `115` | Độ bo góc 4 cạnh khung chat khi xoay ngang (px) |

## Quá trình phát triển (Changelog)

* **v1.0 – v3.x:** Khởi tạo module LSPosed, hook `BubblePositioner` / `BubbleStackView` và thử nghiệm đọc cấu hình từ file ngoài.
* **v4.0 – v4.5:** Chuyển sang đồng bộ cấu hình động qua `Settings.System` + `ContentObserver`; phát hiện dấu `•••` trên HyperOS 4 (`MiuiDecorationDotView`) chỉ cao `12px` và vùng xám dày xuất phát từ `WindowInsets` / đệm `ActionBar`.
* **v4.6 – v4.7:** Cô lập tuyệt đối các hook dùng chung (`TaskView`, `TaskViewTaskController`, `SurfaceControl$Transaction`, `WindowContainerTransaction`) bằng `WeakHashMap` chỉ đăng ký đối tượng của `BubbleExpandedView`, loại bỏ rò rỉ sang Freeform/PiP; bổ sung script `zb_config.sh` chỉnh bằng MT Manager.
* **v4.8 – v4.9:** Sửa lỗi ánh xạ `DecorView -> Activity` (do `DecorContext`) và hook đúng lớp khai báo `dispatchApplyWindowInsets` trong tiến trình Zalo.
* **v5.0:** Nén triệt để vùng đệm trên `144px` của `com.zing.zalo.zview.actionbar.ActionBar` trong `ZaloBubbleActivity`; bắt sớm `leash`/`token` từ `beforeHookedMethod` của `onTaskAppeared`; cho phép tăng/giảm `FRAME_RADIUS` hai chiều; tích hợp tự xin quyền `su` vào `zb_config.sh`.
* **v5.1:** Sửa lỗi cộng dồn `translationY` trên `mBubbleContainer` khiến hàng icon đè lên mép trên khung chat; hỗ trợ giá trị âm cho `TOP_MARGIN` và `GAP`.
* **v5.2:** Tích hợp bảng chỉnh 7 thông số trực tiếp bằng thanh trượt + nút `-`/`+` và nút **Mặc định** (không cần MT Manager hay Root cho module), gửi cấu hình qua Broadcast nội bộ sang `SystemUI`.
* **v5.3:** Chuyển bộ bắt cảm ứng nhấn giữ lên `DecorView.dispatchTouchEvent` (vùng tiêu đề `0` đến `TOP_BAR + 56dp`), nới ngưỡng chống rung tay lên `64px` và rút thời gian giữ xuống `550ms` để tránh bị sự kiện click của thanh tiêu đề Zalo chặn.
* **v5.4:** Bổ sung nhận diện hướng màn hình (`isLandscape`), tính lại chiều cao thực tế khi xoay ngang, tự xóa cache `ActionBar` theo hướng xoay và gửi `ACTION_CANCEL` ngay khi kích hoạt bảng chỉnh để không mở nhầm tab thông tin cuộc trò chuyện.
* **v5.5:** Cân đối lại 4 cạnh màn hình ngang (hook thêm `getExpandedViewYTopAligned`), kéo cột icon dọc vào khỏi mép bị cắt và thu gọn khoảng hở giữa cột icon với khung chat.
* **v5.6:** Tách riêng hoàn toàn giao diện bảng điều khiển 2 tab (**Màn dọc** & **Màn ngang**, tự chuyển lưới 2 cột khi xoay ngang) và 15 khóa cấu hình độc lập (`zb_*` và `zb_l_*`) trong `Settings.System`.