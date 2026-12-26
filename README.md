# Amazfit Family Radar (Android + Ứng dụng đồng hồ T-Rex 2)

Hệ thống gồm **2 phần phối hợp hoàn toàn offline** (không cần Internet, không cần GPS, người thân chỉ cần đeo đồng hồ Amazfit không cần mang điện thoại):

1. **App Android (`app/`)** — Quét sóng Bluetooth (BLE + RSSI) chạy ngầm kể cả khi tắt màn hình, đẩy thông báo rung sang Amazfit T-Rex 2 qua Zepp App và mở cầu nối nội bộ `127.0.0.1:8765`.
2. **Ứng dụng đồng hồ T-Rex 2 (`zepp-watch-app/`, Zepp OS 2.1, màn hình tròn 454×454)** — Khi mở trên đồng hồ sẽ hiển thị **vòng tròn Radar với nhiều mũi tên màu khác nhau đi kèm tên & khoảng cách từng thành viên** (vd: `Be An 3.8m▲`, `Me 8.5m`, `Bo 16m▼`, `Ba Noi MAT`), hỗ trợ chuyển nhanh giữa **chế độ Radar mũi tên**, **chế độ Danh sách**, và **chế độ Xem Demo**.

## Tính năng chính
- **Màn hình Radar nhiều mũi tên trên T-Rex 2:** Hiển thị đồng thời tới 6 mũi tên màu khác nhau kèm tên, mét và ký hiệu xu hướng `▲` (đang lại gần) / `▼` (đang đi xa). Khoảng cách càng gần mũi tên càng tiến sát tâm vòng radar.
- **Hai chế độ cảnh báo linh hoạt (bật/tắt riêng từng thành viên):**
  - **Cảnh báo ĐẾN GẦN (`≤ 2m – 25m`):** Rung T-Rex 2 khi người thân tiến vào bán kính đã chọn.
  - **Cảnh báo ĐI XA / BỊ LẠC (`> 5m – 30m` hoặc mất sóng `10s – 60s`):** Rung T-Rex 2 khi người thân ra khỏi vùng an toàn hoặc mất tín hiệu BLE.
- **Lọc nhiễu sóng thông minh (EMA + Hysteresis + Debounce + Cooldown):** Hạn chế tối đa báo ảo trong nhà / khu đông người.
- **Tự nhận diện đồng hồ Amazfit / Zepp:** Ưu tiên hiển thị các đồng hồ cùng hãng dựa theo tên (`Amazfit`, `T-Rex`, `Zepp`, `Bip`, `GTR`, `GTS`...), Service UUID (`0xFEE0`/`0xFEE1`) và Huami Manufacturer ID (`0x0157`).

## Cách cài ứng dụng lên đồng hồ Amazfit T-Rex 2
1. Cài bản Android **AmazfitFamilyRadar-v1.1.0.apk** lên điện thoại, thêm đồng hồ người thân và bấm **BẬT RADAR**.
2. Cài ứng dụng **Family Radar** lên đồng hồ T-Rex 2 bằng một trong 2 cách:
   - **Cách 1 (Khuyên dùng — dùng Zeus CLI trên máy tính tạo mã QR):**
     ```bash
     cd zepp-watch-app
     npm install
     npx zeus login
     npx zeus preview
     ```
     Sau đó mở **Zepp App → Hồ sơ → Cài đặt → Giới thiệu** (chạm 7 lần vào logo Zepp để bật *Chế độ nhà phát triển / Developer Mode*) → *Hồ sơ → Amazfit T-Rex 2 → Chế độ nhà phát triển → Mini Program → Quét mã QR* để cài trực tiếp lên T-Rex 2.
   - **Cách 2 (Cài file `.zpk` / `.zab` đóng gói sẵn trong thư mục `releases/`):**
     Tải `FamilyRadar-TRex2-v1.1.0.zpk` hoặc `FamilyRadar-TRex2-v1.1.0.zab` và nạp qua công cụ hỗ trợ Zepp OS (Zepp Developer Mode / Zepp Player / Notify for Amazfit).

## Cách build lại từ mã nguồn
- **Android APK:**
  ```bash
  gradle testDebugUnitTest assembleDebug
  ```
- **Zepp OS 2.1 Watch App (T-Rex 2):**
  ```bash
  cd zepp-watch-app && npm install && npx zeus build
  ```
