# NSH Cổ Cầm Auto — Phiên Bản Android

Ứng dụng Android tự động chạm **21 / 36 phím Cổ Cầm** trực tiếp trên game **Nghịch Thủy Hàn Mobile** thông qua `AccessibilityService` (không cần root).

## 1. Cách lấy file `.apk` tự động trên GitHub (Không cần cài Android Studio)
1. Push toàn bộ thư mục này lên repo GitHub của bạn (nhánh `main` hoặc `master`).
2. Vào tab **Actions** trên GitHub → chọn workflow **Build Android APK** → bấm **Run workflow** (hoặc nó tự chạy ngay khi bạn push).
3. Đợi ~1–2 phút chạy xong, kéo xuống mục **Artifacts** và tải **`NSH_CoCam_Auto_Android_APK`** (giải nén ra `app-debug.apk`).
4. Chép file `.apk` sang điện thoại Android và cài đặt.

*(Nếu bạn đã cài sẵn Android Studio trên PC, chỉ cần mở thư mục `nsh-auto-piano-android` → **Build → Build APK(s)**).*

## 2. Cách sử dụng trên điện thoại
1. Mở app **NSH Cổ Cầm Auto**:
   - Bấm **1. Bật Quyền Trợ Năng (Accessibility)** → bật dịch vụ *NSH Cổ Cầm Auto Touch*.
   - Bấm **2. Cấp Quyền Hiển Thị Trên App Khác**.
2. Chọn file `.mid` hoặc dán Sheet chữ/số (`Q-M`, `1-7`).
3. Bấm **🎹 Bật Thanh Điều Khiển Nổi Trên Game**.
4. Mở game **Nghịch Thủy Hàn**, vào giao diện đàn (chọn 36 phím hoặc 21 phím).
5. Bấm nút **🎯 Căn chỉnh** trên thanh nổi → kéo 2 vòng tròn cam khớp vào chấm đầu tiên (**Cao - Đô**) và chấm cuối cùng (**Thấp - Si**) → bấm **✓ Lưu Tọa Độ** (36 chấm sẽ tự động khớp 100%).
6. Bấm **▶ Đánh** để nhân vật tự chơi nhạc!
