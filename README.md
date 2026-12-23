# Bếp Mộc | Đồ án Cơ sở 4

Lê Hồ Anh Dũng · 24AI011 · 24AI · VKU · GVHD TS. Nguyễn Quang Vũ

[Menu bàn 01](http://localhost:8080/?table=BAN01) · [Nhân viên, KDS và quản trị](http://localhost:8080/ops/) · [Báo cáo và sơ đồ](docs/BAO-CAO-DACS4.md) · [API](docs/API.md) · [Kiểm thử](docs/TESTING.md)

## Chạy trên Windows

Tại thư mục gốc, dùng Java 17, Python 3.12 và Maven 3.9. Lệnh PowerShell `./start.ps1` tự dùng Maven đã tải trong .tools nếu có. Máy chủ AI dùng cổng 8000. Spring Boot phục vụ HTML, REST và WebSocket tại 8080. Cấu hình này dùng H2 tại data/bepmoc và chuyển sự kiện trực tiếp từ outbox đến STOMP. Dừng Java bằng Ctrl+C nếu chạy từ terminal.

Cách chạy thủ công trong hai terminal riêng

```powershell
python -B ai-service/server.py
```

```powershell
mvn -f backend/pom.xml package
java -jar backend/target/restaurant-1.0.0.jar
```

## Trình diễn

1. Mở menu khách, chọn hai phần phở, nhập MOC10 và gửi đơn. VAT mẫu 8% trên giá sau giảm, tổng 134.136 ₫.
2. Mở /ops/ ở cửa sổ khác. Tài khoản nội bộ là `staff`, `kitchen`, `manager`, `admin`. Khách có thể dùng `customer` hoặc vào thẳng bằng QR. Mật khẩu mẫu chung `BepMoc@123`.
3. Tại bếp, chuyển món qua chế biến, sẵn sàng, đã phục vụ. Xem thay đổi bên khách, chọn thanh toán mô phỏng rồi mở hóa đơn. Nhân viên đóng bàn khi hoàn tất.
4. Xem doanh thu, kho và dự báo bằng manager. Admin có thể đổi VAT, quản lý quyền, tạo lại QR và xem nhật ký. Dữ liệu 84 ngày trước là giả lập. Dự báo dùng ngày đã kết thúc.

## Docker Compose

Chạy `docker compose up --build` tại gốc, truy cập [menu Docker](http://localhost:8081/) hoặc [quản trị Docker](http://localhost:8081/ops/). Dùng `docker compose down` để dừng. PostgreSQL 16 giữ dữ liệu trong volume restaurant. Redis 7 lưu cache và chuyển tiếp sự kiện. Spring chạy [schema.sql](backend/src/main/resources/schema.sql) và [Seed](backend/src/main/java/vn/bepmoc/Seed.java) tự tạo dữ liệu khi khởi tạo. Giao diện đóng gói cùng JAR.

## Cấu hình thử nghiệm

Mặc định chỉ mở trên máy cục bộ. Điện thoại cần địa chỉ máy chủ truy cập được qua mạng, không dùng localhost của máy tính. Khi triển khai cho thiết bị khác, dùng reverse proxy HTTPS hỗ trợ nâng cấp WebSocket /ws, đặt PUBLIC_URL đúng tên miền không có dấu / cuối và tạo QR theo địa chỉ đó. Không công khai bản demo dùng tài khoản mẫu.

Đặt biến môi trường (Compose đọc .env) gồm DB_PASSWORD, JWT_SECRET ngẫu nhiên tối thiểu 32 ký tự, SEED_PASSWORD riêng tối thiểu 12 ký tự. Khi không đặt JWT_SECRET ở demo, token hết hiệu lực sau mỗi lần khởi động. DEMO=false tắt cổng mô phỏng và chỉ tạo admin cùng bàn trên CSDL mới. Tắt demo trên CSDL cũ vẫn giữ tài khoản cũ. Không đưa khóa vào Git.

Để dùng [VNPay Sandbox](https://sandbox.vnpayment.vn/apis/docs/thanh-toan-pay/pay.html), đặt VNPAY_TMN_CODE, VNPAY_HASH_SECRET, PUBLIC_URL HTTPS, đăng ký IPN tại /api/payments/callback. Đường dẫn /api/payments/return chỉ quay về menu. Kết quả thanh toán do IPN xác nhận. Không tích hợp MoMo. Bản thử nghiệm chưa có quy trình hoàn tiền hay xuất hóa đơn thuế.

[Thuật toán AI](ai-service/README.md) · [Nguồn tài nguyên giao diện](frontend/assets/SOURCES.md)
"# dacs4" 
