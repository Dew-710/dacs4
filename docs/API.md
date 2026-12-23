# API Bếp Mộc

Tiền là số nguyên VND, thời gian nghiệp vụ theo giờ Việt Nam. Tiền tố REST là `/api`. Thân yêu cầu JSON trừ callback. Xác thực qua `Authorization: Bearer <token>` và `X-Table-Token: <sessionToken>`. JWT có hạn 8 giờ. Phiên bàn cho phép đặt món 4 giờ. Mã lỗi 400 dữ liệu sai, 401 cần xác thực, 403 thiếu quyền, 404 không tồn tại, 409 xung đột, 429 quá nhiều yêu cầu, 503 dịch vụ chưa sẵn sàng.

## Khách và xác thực

| Phương thức và đường dẫn | Dữ liệu |
| --- | --- |
| POST /auth/register, /auth/login | username, password, thêm fullName khi đăng ký. Trả token, id, username, role, fullName |
| GET /qr/{tableCode} | Ví dụ BAN01. Nhận tableId, tableNumber, sessionToken, menu, vatRate, demo, vnpay. Gửi lại token để khôi phục phiên |
| GET /menu, /menu/{id} | Món, giá, danh mục, ảnh, trạng thái, tồn |
| POST /ai/recommend | `{"context":{"viewed":[1,2]}}`. Trả modelVersion và items có menuItemId, score |
| GET /vouchers/MOC10?amount=138000 | Xem trước discountAmount |
| POST /orders | `{"items":[{"menuItemId":1,"quantity":2,"note":"Ít hành"}],"voucherCode":"MOC10"}`. Khách gửi token bàn, nhân viên gọi hộ thêm tableId |
| GET /orders, /orders/{id} | Lịch sử theo tài khoản hoặc phiên khách. Nội bộ xem danh sách đơn đang xử lý. Có items, version, finalAmount, invoiceNumber khi đã trả |
| POST /requests | note yêu cầu hỗ trợ |
| POST /payments/create | orderId và method DEMO, VNPAY hoặc BANK_TRANSFER, chuyển trình duyệt đến paymentUrl |
| GET /payments/check/{ref} | Đối soát giao dịch chuyển khoản qua Sieuthicode; trả `paid: true` khi nội dung và số tiền khớp |
| POST /payments/webhook | Nhận giao dịch từ Sieuthicode, xác thực `X-Webhook-Secret` hoặc secret trong JSON, tự động hoàn tất đơn khi nội dung và số tiền khớp |
| GET hoặc POST /payments/callback | Tham số VNPay query hoặc form, xác minh HMAC SHA512, mã merchant, tham chiếu, số tiền và trạng thái. RspCode 00 đã nhận, 02 đã xử lý, 04 sai tiền, 97 sai chữ ký |

## Nội bộ

Quản lý và admin có quyền nhân viên. Bếp đọc đơn và cập nhật món.

| Phương thức và đường dẫn | Quyền và dữ liệu |
| --- | --- |
| POST /orders/{id}/confirm | Nhân viên xác nhận |
| PATCH /orders/{id}/items/{itemId}/status | Bếp hoặc nhân viên gửi status và version hiện tại. PENDING → PREPARING → READY → SERVED |
| GET /tables, POST /tables/{id}/open hoặc /close | Nhân viên. Bàn FREE, OCCUPIED, RESERVED |
| GET /tables/{id}/qr.png, POST /tables/{id}/rotate | Nhân viên tải PNG có thể truyền baseUrl, chỉ admin đổi mã |
| GET hoặc POST /bookings, PATCH /bookings/{id} | Nhân viên gửi tableId, customerName, phone, partySize, bookingTime dạng ISO local. PATCH status SEATED hoặc CANCELLED |
| GET /requests, POST /requests/{id}/resolve | Nhân viên xử lý yêu cầu |
| POST /menu, PUT hoặc DELETE /menu/{id} | Quản lý gửi name, category, description, imageUrl, price, stockQuantity, status AVAILABLE hoặc SOLD_OUT |
| GET hoặc PUT /inventory | Quản lý gửi id, quantity dương để nhập, âm để xuất |
| GET /admin/dashboard/revenue?days=7, GET /admin/forecast | Quản lý xem tổng, kỳ trước, chuỗi ngày, dự báo 7 ngày |
| GET hoặc POST /admin/vouchers, PUT /admin/vouchers/{id} | Quản lý gửi code, discountValue phần trăm, minOrder, validTo, usageLimit |
| GET hoặc POST /admin/users, PUT /admin/users/{id} | username, fullName, role, status, password. Quản lý chỉ thao tác STAFF và KITCHEN. Admin quản lý các vai trò |
| GET /admin/logs, GET hoặc PUT /admin/settings | Admin xem log và sức khỏe, PUT vatRate |

`PUT /admin/settings` cũng nhận `sieuthicodeUrl` (URL lịch sử giao dịch có `{TOKEN}`), `sieuthicodeToken`, `bankAccount`, `bankName`, `bankCode`, `bankAccountName` và `bankTransferPrefix`. `bankCode` là mã VietQR như `MB`, `VCB` hoặc BIN sáu chữ số; nếu bỏ trống, hệ thống thử suy ra từ tên ngân hàng. Trang chuyển khoản tạo ảnh VietQR động ngay trên máy chủ với đúng số tiền và nội dung của đơn, không gửi thông tin thanh toán tới dịch vụ tạo QR bên ngoài. Ví dụ URL lịch sử: `https://api.sieuthicode.net/historyapimbbank/{TOKEN}`. Token chỉ nên nhập trong khu vực admin và không commit vào mã nguồn.

Webhook URL dùng trong trang quản trị: `/api/payments/webhook`. Cấu hình `sieuthicodeWebhookSecret` và nhập cùng giá trị này vào API Signature của dịch vụ webhook. Máy chủ chấp nhận giá trị qua header `signature`, `X-Webhook-Secret` hoặc `X-API-Key`.

## STOMP

Kết nối /ws cùng origin. Truyền header xác thực ở CONNECT. Đăng ký /topic/kds/1 cho nội bộ, /topic/order/{id} theo quyền đơn hoặc /topic/table/{id} theo bàn. Máy khách chỉ nhận thông báo dạng `{"type":"ORDER_CREATED","tableId":1,"orderId":743}`. Các sự kiện khác gồm ORDER_ITEM_STATUS_CHANGED, PAYMENT_COMPLETED, TABLE_SESSION_CLOSED. Khi nhận sự kiện hoặc kết nối lại, đọc trạng thái qua REST. Outbox thử lại nếu phát thất bại. Không có xác nhận từng trình duyệt đã nhận hoặc phát lại đầy đủ lịch sử khi mất mạng.
