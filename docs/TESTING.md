# Biên bản kiểm thử Bếp Mộc

Môi trường Windows, Java 17, Spring Boot 3.5.11, H2 bộ nhớ ở chế độ PostgreSQL, STOMP nội bộ, Python 3.12, trình duyệt Edge. Dữ liệu giả lập.

| Phép thử | Kết quả |
| --- | --- |
| Maven, RestaurantTest | 4/4 đạt. Kiểm tra phân quyền 5 vai trò trên log và kho, từ chối đọc đơn khác phiên, tính tiền và IPN nội bộ có chữ ký, hai đơn tranh suất cuối, rollback thiếu nguyên liệu |
| Python unittest | 10/10 đạt, gồm API HTTP, gợi ý và dự báo |
| Node, 12 phiên ở 12 bàn | Nhận đủ 12 mã đơn khác nhau trên /topic/kds/1. Tối đa 43 ms đến khi đọc xong phản hồi HTTP và 158 ms đến khi nhận sự kiện tính từ lúc gửi từng đơn |
| Giao diện khách | Đơn #744, hai phần phở, giảm 13.800 ₫, VAT 9.936 ₫, thanh toán DEMO 134.136 ₫, xem lại BM-744. Ba cập nhật PATCH đến DOM lần lượt 98, 110, 108 ms |
| Bàn và bếp | Đặt chỗ, nhận bàn, gọi hộ, chuyển trạng thái, thanh toán và đóng bàn 12. Đã mở màn hình quản trị và dự báo |
| Hiển thị | Menu đã kiểm tra từ 320 đến 1440 px, không tràn ngang trang |

## Tái hiện

Chạy từ thư mục gốc

```powershell
mvn -f backend/pom.xml test
python -B -m unittest discover -s ai-service -v
python -B ai-service/evaluate.py
```

Dùng Node 22 trở lên, chạy `node tests/realtime.mjs` trên máy chủ demo mới có 12 bàn trống. Biến TEST_SERVER mặc định http://127.0.0.1:8080. Phép thử tạo 12 đơn và trừ kho, chỉ dùng với dữ liệu thử. Để cô lập, dùng cổng riêng và đặt DB_URL thành `jdbc:h2:mem:load;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE`.

Đây là một lượt đo trên localhost. Chưa đánh giá tải dài hạn, lỗi Redis, nhiều instance, PostgreSQL thật hoặc giao dịch VNPay bên ngoài. Kiểm thử IPN gọi trực tiếp bộ xử lý với khóa thử, không xác minh kết nối merchant. Các số đo AI trong báo cáo dùng bộ dữ liệu sinh riêng.
