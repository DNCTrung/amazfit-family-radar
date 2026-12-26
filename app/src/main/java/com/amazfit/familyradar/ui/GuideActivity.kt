package com.amazfit.familyradar.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.amazfit.familyradar.databinding.ActivityGuideBinding

class GuideActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGuideBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGuideBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnGuideBack.setOnClickListener { finish() }

        binding.tvGuideBody.text = """
BƯỚC 1 — Bật phát sóng Bluetooth trên đồng hồ Amazfit của NGƯỜI THÂN
(Người thân không cần mang điện thoại khi đi chơi)

1. Mở ứng dụng Zepp đang ghép nối với đồng hồ người thân (chỉ cần làm 1 lần duy nhất).
2. Vào Hồ sơ (Profile) → Chọn đồng hồ Amazfit của người thân → Cài đặt thiết bị.
3. Tìm mục "Có thể phát hiện" (Discoverable / Bluetooth visibility) và BẬT LÊN.
• Lưu ý: Khi người thân đi ra ngoài không mang theo điện thoại của họ, đồng hồ Amazfit cũng sẽ tự động phát sóng BLE liên tục để chờ kết nối — app này sẽ bắt được sóng đó ở khoảng cách 5–30m mà không cần Internet hay GPS!

━━━━━━━━━━━━━━━━━━━━━━━━━━━━

BƯỚC 2 — Bật đẩy cảnh báo rung sang Amazfit T-Rex 2 của BẠN

1. Mở ứng dụng Zepp trên điện thoại của bạn (đang kết nối với T-Rex 2).
2. Vào Hồ sơ → Amazfit T-Rex 2 → Thông báo và nhắc nhở → Thông báo ứng dụng (App alerts).
3. Bật "Thông báo ứng dụng" và tích chọn "Amazfit Family Radar".
4. Quay lại app này và bấm nút "🔔 Thử rung T-Rex 2" — nếu T-Rex 2 rung và hiện thông báo là đã kết nối thành công!

• Mẹo: App tách riêng 2 kênh thông báo: kênh chạy ngầm (im lặng, không đẩy sang đồng hồ) và kênh Cảnh báo Gia đình (ưu tiên cao, tự đẩy sang T-Rex 2).

━━━━━━━━━━━━━━━━━━━━━━━━━━━━

BƯỚC 3 — Thêm đồng hồ người thân & Bật Radar

1. Bấm "+ Thêm đồng hồ" → App tự quét xung quanh và gắn nhãn "⌚ Amazfit" cho đồng hồ cùng hãng.
2. Chạm chọn đồng hồ người thân, đặt tên (vd: Bé An, Bà Nội), chỉnh khoảng cách:
   • Báo ĐẾN GẦN: mặc định ≤ 8m (hợp khu đông người / siêu thị / trong nhà).
   • Báo ĐI XA / BỊ LẠC: mặc định > 15m hoặc mất sóng quá 20 giây.
3. Bấm "BẬT RADAR" → Bạn có thể tắt màn hình bỏ điện thoại vào túi, app dùng bộ lọc phần cứng Bluetooth theo MAC nên vẫn quét liên tục ngay cả khi khóa máy.

━━━━━━━━━━━━━━━━━━━━━━━━━━━━

BƯỚC 4 — Mẹo đo khoảng cách chính xác hơn

• Sóng Bluetooth bị giảm khi có tường bê tông, thang máy hoặc đám đông che chắn — khoảng cách hiển thị là ước lượng từ cường độ sóng (RSSI).
• Bạn nên đi thử ở khoảng cách thực tế (vd 10m), xem chỉ số mét hiển thị trên màn hình rồi kéo thanh ngưỡng cho phù hợp nhất với môi trường thực tế.
• Hãy tắt "Tối ưu hóa pin" (Battery Optimization) cho app này để Android không tự đóng dịch vụ quét ngầm.

━━━━━━━━━━━━━━━━━━━━━━━━━━━━

BƯỚC 5 — Cài ứng dụng Radar Mũi Tên lên mặt đồng hồ T-Rex 2 (tùy chọn)

1. Khi Radar trên điện thoại đang BẬT, app tự mở cầu nối nội bộ hoàn toàn offline (127.0.0.1:8765).
2. Cài gói Mini Program "Family Radar" (trong thư mục zepp-watch-app / trang Release GitHub) lên T-Rex 2 qua Zepp App Developer Mode (Hồ sơ → Cài đặt → Giới thiệu → chạm 7 lần vào logo Zepp để bật Chế độ nhà phát triển).
3. Mở app "Family Radar" ngay trên đồng hồ T-Rex 2 để xem giao diện Radar với nhiều mũi tên màu kèm tên + khoảng cách của từng thành viên!
        """.trimIndent()
    }
}
