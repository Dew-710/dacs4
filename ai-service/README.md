# Dịch vụ AI nội bộ

Dùng Python từ 3.11, đã thử trên Python 3.12. Dịch vụ chỉ dùng thư viện chuẩn, xử lý dữ liệu trong từng yêu cầu và không lưu thông tin khách hàng trên đĩa. Backend chịu trách nhiệm xác thực, lọc món đang bán, lấy lịch sử, lưu điểm gợi ý và phiên bản mô hình.

Tại thư mục gốc của dự án, chạy các lệnh sau để kiểm thử, đánh giá và khởi động.

```powershell
python -B -m unittest discover -s ai-service -v
python -B ai-service/evaluate.py
python -B ai-service/server.py
```

Mặc định lắng nghe tại `127.0.0.1:8000`. Biến `HOST` và `PORT` cho phép thay đổi địa chỉ. Docker dùng `0.0.0.0:8000` trong mạng nội bộ. Không công khai cổng này ra Internet vì máy chủ HTTP thử nghiệm không xác thực người gọi. Dùng `GET /health` để kiểm tra trạng thái và phiên bản cả hai mô hình.

Gửi JSON UTF-8 kèm `Content-Length`, tối đa 8 MiB. Lỗi dữ liệu trả về HTTP 400, đường dẫn chưa hỗ trợ trả 404, dữ liệu quá lớn trả 413.

## Gợi ý món

Ví dụ yêu cầu `POST /recommend` cho khách có tài khoản đã xem món số 2.

```json
{
  "customerId": 7,
  "context": {"viewed": [2]},
  "limit": 4,
  "menu": [
    {"id": 1, "name": "Mì Quảng", "category": "Mì", "price": 55000},
    {"id": 2, "name": "Trà gừng", "category": "Trà", "price": 20000}
  ],
  "history": [
    {"customerId": 7, "orderId": 10, "menuItemId": 1, "quantity": 2},
    {"customerId": null, "orderId": 11, "menuItemId": 2, "quantity": 1}
  ]
}
```

Kết quả có `modelVersion`, `items` gồm các cặp `menuItemId` và `score` theo điểm giảm dần cùng `metrics` chứa `k`, `precision`, `recall`, `samples`. Điểm từ 0 đến 1 thể hiện thứ tự ưu tiên. Có thể gợi ý mua lại. Mặc định lấy tối đa 4 món. Dịch vụ hỗ trợ 500 món, 50.000 dòng lịch sử và tối đa 30 gợi ý.

Mỗi món có một véc-tơ số lượng theo khách. Với `customerId=null`, mỗi giỏ hàng là một người dùng riêng. Hàm xếp hạng kết hợp độ tương đồng cosine (55%), cùng danh mục (35%) và độ gần về giá (10%). Món trùng với món quan tâm nhận hệ số 0,65. Hồ sơ sở thích lấy tối đa 10 món theo trọng số từ số lượng mua và 10 lượt xem gần nhất. Điểm cuối gồm 80% mức phù hợp với hồ sơ và 20% độ phổ biến. Khách chưa có hồ sơ được gợi ý theo độ phổ biến. Khi chưa có lịch sử, điểm bằng nhau được xếp theo mã món tăng dần.

Để đo Precision@K và Recall@K, dịch vụ giữ lại 20% số giỏ mới nhất, làm tròn xuống và giới hạn ở 50 giỏ. Giả định `orderId` tăng dần theo thời gian tạo. Các giỏ này không được dùng để huấn luyện khi đánh giá. Precision tính số món trúng chia cho K, Recall chia cho số món khác nhau trong giỏ. Hai giá trị là trung bình theo giỏ, thuộc đoạn [0, 1]. Khi có ít hơn 5 giỏ, cả hai giá trị là `null`. Khi phục vụ người dùng, mô hình sử dụng toàn bộ lịch sử được gửi lên.

## Dự báo

Ví dụ yêu cầu `POST /forecast`. Dữ liệu theo ngày địa phương đã chốt sổ. Số lượng nguyên liệu dùng đơn vị kho tương ứng.

```json
{
  "days": 7,
  "series": [
    {"date": "2026-12-01", "revenue": 900000, "items": {"1": 12}, "ingredients": {"2": 1.5}},
    {"date": "2026-12-02", "revenue": 750000, "items": {"1": 10}, "ingredients": {"2": 1.25}}
  ]
}
```

Kết quả gồm `modelVersion`, `method`, `forecast` và `metrics`. Mỗi dòng dự báo trả `date`, `revenue`, `lower`, `upper`, `items`, `ingredients`. Tiền làm tròn đến đồng, số lượng kỳ vọng làm tròn đến ba chữ số thập phân. Dự báo từ 1 đến 30 ngày, mặc định 7. Dịch vụ xử lý chuỗi từ 1 đến 1.095 ngày, tối đa 500 mã cho từng nhóm. Ngày bị thiếu giữa hai mốc và mã có số lượng bị thiếu được coi là không phát sinh giao dịch. Cần kiểm tra lỗi nhập liệu trước khi truyền dữ liệu vì một ngày mất dữ liệu sẽ kéo dự báo xuống.

| Số ngày | Phương pháp | Cách tính |
| --- | --- | --- |
| 1 đến 6 | `mean` | Trung bình các ngày đã biết |
| 7 đến 13 | `weekly-naive` | Lặp lại tuần gần nhất |
| Từ 14 | `sarima` | SARIMA(1,0,0)(0,1,0)[7] có hệ số chặn |

Từng chuỗi doanh thu, món và nguyên liệu được ước lượng độc lập. Dùng sai phân tuần `z[t] = y[t] - y[t-7]`, ước lượng `z[t] = a + b*z[t-1] + e[t]` theo bình phương tối thiểu, sau đó giới hạn hệ số b trong đoạn [-0,95, 0,95] và tính lại hệ số chặn. Dự báo lặp theo ngày, bỏ phần âm. Mô hình chưa xét lễ, khuyến mãi hay món bị hết hàng. Tổng doanh thu dự báo có thể khác tổng giá trị từng món.

Mỗi ngày trong tối đa 14 ngày cuối được dự báo từ dữ liệu trước ngày đó, với tối thiểu 7 ngày huấn luyện. RMSE đo sai số doanh thu bằng đồng. MAPE tính theo phần trăm, bỏ qua ngày doanh thu bằng 0. `samples` và `mapeSamples` cho biết số mẫu tương ứng. Khi không có mẫu hợp lệ, chỉ số trả về là `null`. Biên độ tham khảo ở ngày thứ h là `1,96 × RMSE × √h`. Khi thiếu RMSE, thay bằng độ lệch chuẩn lịch sử. Khoảng này chưa được hiệu chuẩn xác suất bao phủ.

## Kết quả thử nghiệm

`evaluate.py` dùng seed 24, tạo 3.191 đơn giả lập trong 84 ngày với 20 món, khách quen, khách vãng lai và mức bán cao hơn vào cuối tuần. Mỗi đơn có hai món cùng danh mục. Số liệu dưới đây chỉ mô tả bộ mô phỏng. Cần đánh giá lại trên giao dịch thật trước khi dùng để lập kế hoạch nhập hàng.

| Phép đo | Kết quả | Tập kiểm tra |
| --- | ---: | --- |
| Precision@4 | 24% | 50 giỏ mới nhất |
| Recall@4 | 48% | 50 giỏ mới nhất |
| Precision@4 của bốn món bán chạy nhất | 9,5% | Cùng 50 giỏ |
| Recall@4 của bốn món bán chạy nhất | 19% | Cùng 50 giỏ |
| MAPE | 6,64% | 14 ngày cuối, dự báo trước một ngày |
| RMSE | 382.694,27 đồng | 14 ngày cuối, dự báo trước một ngày |
| MAPE khi lấy doanh thu cùng thứ tuần trước | 7,42% | Cùng 14 ngày |
| RMSE khi lấy doanh thu cùng thứ tuần trước | 410.032,75 đồng | Cùng 14 ngày |
| Trung vị thời gian gợi ý | 46,99 ms | 15 lần chạy hàm trên máy thử |
| Trung vị thời gian dự báo | 3,39 ms | 15 lần chạy hàm trên máy thử |

Các thời gian đo chỉ gồm xử lý trong Python. Truy vấn cơ sở dữ liệu, truyền HTTP và ghi log cần được đo riêng trong kiểm thử toàn hệ thống.
