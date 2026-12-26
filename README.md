# Amazfit Family Radar (Android + Amazfit T-Rex 2)

Ứng dụng Android chạy ngầm **hoàn toàn offline** (không cần Internet, không cần GPS, người thân không cần mang điện thoại) giúp quét sóng Bluetooth (BLE + RSSI) từ đồng hồ Amazfit của các thành viên gia đình ở cự ly gần **5m – 30m** và đẩy cảnh báo rung trực tiếp lên **Amazfit T-Rex 2** qua Zepp App.

## Tính năng chính
- **Hai chế độ cảnh báo linh hoạt (bật/tắt riêng từng thành viên):**
  - **Cảnh báo ĐẾN GẦN (`≤ 2m – 25m`):** Rung T-Rex 2 khi người thân tiến vào bán kính đã chọn.
  - **Cảnh báo ĐI XA / BỊ LẠC (`> 5m – 30m` hoặc mất sóng `10s – 60s`):** Rung T-Rex 2 khi người thân ra khỏi vùng an toàn hoặc mất tín hiệu BLE.
- **Lọc nhiễu sóng thông minh (EMA + Hysteresis + Debounce + Cooldown):** Hạn chế tối đa báo ảo khi sóng Bluetooth dao động trong nhà / khu đông người.
- **Tự nhận diện đồng hồ Amazfit / Zepp:** Khi quét thêm thiết bị, app ưu tiên hiển thị các đồng hồ cùng hãng dựa theo tên (`Amazfit`, `T-Rex`, `Zepp`, `Bip`, `GTR`, `GTS`...), Service UUID (`0xFEE0`/`0xFEE1`) và Manufacturer ID của Huami (`0x0157`).
- **Chạy ngầm kể cả khi khóa màn hình:** Sử dụng bộ lọc phần cứng `ScanFilter` theo địa chỉ MAC và tự làm mới chu kỳ quét mỗi 20 phút (tránh giới hạn throttle 30 phút của Android).
- **Tách riêng 2 kênh thông báo:** Kênh trạng thái chạy ngầm (`ongoing=true`, im lặng — không làm phiền T-Rex 2) và kênh Cảnh báo Gia đình (`IMPORTANCE_HIGH`, `ongoing=false` — đẩy rung thẳng sang T-Rex 2 qua Zepp App).

## Cách build lại từ mã nguồn
```bash
gradle testDebugUnitTest assembleDebug
```
File APK đầu ra: `app/build/outputs/apk/debug/app-debug.apk`.
