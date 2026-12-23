**ĐẠI HỌC ĐÀ NẴNG**  
**TRƯỜNG ĐẠI HỌC CÔNG NGHỆ THÔNG TIN VÀ TRUYỀN THÔNG VIỆT – HÀN**  
**KHOA KHOA HỌC MÁY TÍNH**

# BÁO CÁO ĐỒ ÁN CƠ SỞ 4

## Xây dựng hệ thống thử nghiệm quản lý nhà hàng thông minh tích hợp trí tuệ nhân tạo và xử lý thời gian thực

| Thông tin | Nội dung |
| --- | --- |
| Sinh viên thực hiện | Lê Hồ Anh Dũng |
| Mã sinh viên | 24AI011 |
| Lớp | 24AI |
| Giảng viên hướng dẫn | TS. Nguyễn Quang Vũ |
| Sản phẩm thử nghiệm | Bếp Mộc, ứng dụng web theo mô hình máy khách và máy chủ |
| Thời lượng dự kiến | 8 tuần |
| Thời điểm báo cáo | Đà Nẵng, tháng 12 năm 2026 |

---

## Tóm tắt

Khi một bàn gọi thêm món, bếp cần nhận đúng số lượng và ghi chú, khách cần biết tiến độ, còn người quản lý cần phân biệt món đã gọi với doanh thu đã thu tiền. Đồ án xây dựng hệ thống Bếp Mộc cho một nhà hàng thử nghiệm. Điểm kết nối giữa ba nhu cầu này là đơn hàng gắn với một phiên sử dụng bàn. Hệ thống lưu từng dòng món, chuyển trạng thái qua màn hình bếp và ghi nhận doanh thu theo hóa đơn.

Ứng dụng sử dụng Spring Boot, cơ sở dữ liệu quan hệ và STOMP trên WebSocket. Dịch vụ Python xếp hạng món bằng lịch sử mua, lượt xem và thuộc tính món, đồng thời dự báo doanh thu và nhu cầu theo ngày. Trên bộ dữ liệu mô phỏng độc lập gồm 3.191 đơn, bốn gợi ý đầu tiên đạt độ bao phủ trung bình 48% số món trong giỏ kiểm tra. Dự báo doanh thu trước một ngày đạt sai số phần trăm tuyệt đối trung bình 6,64%. Hai kết quả mô tả hành vi của mô hình trong điều kiện mô phỏng. Chưa có dữ liệu vận hành thực tế để ước tính mức tăng doanh thu hay giảm hao hụt.

**Từ khóa** gồm gọi món qua QR, điều phối bếp, WebSocket, giao dịch cơ sở dữ liệu, lọc cộng tác và dự báo chuỗi thời gian.

## Mục lục

1. [Chương 1. Bài toán và yêu cầu](#chuong-1)
2. [Chương 2. Phân tích, thiết kế và cài đặt](#chuong-2)
3. [Chương 3. Thử nghiệm và đánh giá](#chuong-3)
4. [Kết luận và hướng phát triển](#ket-luan)
5. [Tài liệu tham khảo](#tham-khao)
6. [Phụ lục](#phu-luc)

<a id="chuong-1"></a>

# Chương 1. Bài toán và yêu cầu

## 1.1. Đặt vấn đề

Giả sử bàn 01 gọi hai phần phở, trong đó một phần không hành. Nếu nhân viên chỉ ghi tổng số phần, bếp khó xác định món cần chế biến riêng. Nếu bếp đánh dấu hoàn tất cả đơn ngay khi phần đầu tiên làm xong, màn hình khách hiển thị sai. Nếu báo cáo sử dụng giá thực đơn hiện tại để tính lại hóa đơn cũ, thay đổi giá ngày mai sẽ làm thay đổi doanh thu hôm nay. Tình huống này cho thấy hệ thống cần lưu đơn theo từng dòng có ghi chú, tiến độ và đơn giá tại thời điểm đặt.

Việc chuyển đơn đến bếp còn tạo ra một vấn đề khác. Máy chủ có thể ghi đơn thành công nhưng dừng trước khi gửi thông báo. Vì vậy đơn và yêu cầu phát thông báo cần được ghi cùng nhau. Khi thiết bị bếp kết nối lại, nó cần đọc trạng thái hiện hành để tiếp tục phục vụ.

Đề tài xuất phát từ đặc tả nghiệp vụ cho một nhà hàng thử nghiệm. Các tình huống trong báo cáo là kịch bản phân tích. Báo cáo không sử dụng khảo sát thực địa, phỏng vấn nhân viên hay dữ liệu cá nhân của khách thật.

## 1.2. Mục tiêu và phạm vi

Đồ án đặt ra ba câu hỏi.

1. Làm thế nào để một lượt quét QR xác định đúng bàn, giữ được lịch sử của từng đơn và phân biệt các lượt khách kế tiếp?
2. Làm thế nào để bếp và khách theo dõi cùng một trạng thái khi hai thiết bị cùng thao tác hoặc kết nối tạm thời gián đoạn?
3. Trên cùng tập kiểm tra, mô hình gợi ý có tìm được nhiều món khách chọn hơn danh sách bán chạy và mô hình dự báo có giảm sai số so với lấy doanh thu cùng thứ tuần trước hay không?

Phạm vi gồm một cơ sở, phục vụ tại bàn, đặt bàn trước, quản lý thực đơn, nguyên liệu, khuyến mãi, hóa đơn nội bộ và phân tích doanh thu. Đồ án chọn VNPAY cho phương thức thanh toán trực tuyến thử nghiệm. Kết nối MoMo, quản lý chuỗi nhà hàng, kế toán chuyên sâu, phát hành hóa đơn điện tử liên thông cơ quan thuế và huấn luyện mô hình trên cụm máy nằm ngoài bản thử nghiệm này.

## 1.3. Tác nhân và ca sử dụng

| Mã | Tác nhân | Công việc | Kết quả cần quan sát |
| --- | --- | --- | --- |
| UC01 | Khách tại bàn | Quét QR, tìm món, xem gợi ý, chọn số lượng, thêm ghi chú | Bàn và giỏ hàng đúng với lựa chọn |
| UC02 | Khách hoặc phục vụ | Gửi đơn | Có mã đơn, giá và tiến độ từng món |
| UC03 | Phục vụ | Quản lý lượt sử dụng bàn, đặt trước và yêu cầu hỗ trợ | Nhận biết bàn cần phục vụ, tránh đóng bàn khi còn công nợ |
| UC04 | Nhân viên bếp | Xem màn hình bếp, nhận làm và báo món sẵn sàng | Khách và nhân viên thấy đúng tiến độ |
| UC05 | Khách hoặc phục vụ | Áp ưu đãi, thanh toán, xem hóa đơn | Đơn được thanh toán một lần, số tiền đối chiếu được |
| UC06 | Quản lý | Điều chỉnh thực đơn, kho và voucher, theo dõi doanh thu | Có số liệu theo kỳ, cảnh báo tồn thấp và dự báo |
| UC07 | Quản trị viên | Quản lý tài khoản, cấu hình và nhật ký | Truy được thay đổi và giới hạn quyền theo vai trò |

Khách vãng lai sử dụng thông tin phiên bàn. Tài khoản đã đăng nhập được nhận diện bằng mã người dùng. Bốn nhóm vận hành gồm `STAFF`, `KITCHEN`, `MANAGER` và `ADMIN`. Việc ẩn nút trên giao diện chỉ giúp đơn giản hóa thao tác. Máy chủ phải kiểm tra quyền ở mỗi chức năng.

### Đặc tả UC02 và UC04

**Điều kiện đầu vào.** Bàn có phiên hợp lệ. Khách đã chọn món, có thể kèm ghi chú. Thiết bị bếp đã đăng nhập và kết nối với máy chủ.

**Luồng chính.** Máy chủ lấy giá đang áp dụng, kiểm tra khả năng cung ứng, ghi đơn và các dòng món. Màn hình bếp nhận thông báo và lấy danh sách công việc mới. Nhân viên chuyển từng dòng từ chờ chế biến sang đang làm, sẵn sàng và đã phục vụ. Các thiết bị liên quan cập nhật thông tin đơn.

**Ngoại lệ.** Khi một món không còn đủ nguyên liệu, toàn bộ yêu cầu đặt món phải được hoàn tác. Khi hai thiết bị cập nhật cùng một phiên bản dòng món, chỉ một thay đổi được chấp nhận. Thiết bị còn lại cần đọc dữ liệu mới trước khi thao tác tiếp.

**Điều kiện kết thúc.** Mỗi dòng có thể đối chiếu với trạng thái đã lưu và lịch sử thay đổi. Đơn hàng chưa tạo doanh thu cho đến khi có hóa đơn thanh toán thành công.

## 1.4. Yêu cầu phi chức năng và cách đo

| Yêu cầu | Mục tiêu thiết kế | Cách kiểm chứng |
| --- | --- | --- |
| Độ trễ REST | Dưới 500 ms với yêu cầu thông thường | Đo từ lúc gửi đến khi đọc xong phản hồi, tách khởi động và lưu lượng ổn định |
| Đồng bộ bếp | Dưới 1 giây | Ghi thời điểm gửi đơn, nhận sự kiện và hiển thị trên KDS bằng cùng đồng hồ |
| Nhất quán | Không tạo nửa đơn hoặc trừ kho dở dang | Gây lỗi ở dòng cuối và kiểm tra lại bảng đơn, dòng món, tồn kho và sự kiện |
| Phân quyền | Giới hạn theo năm vai trò và chủ đơn | Thử cùng thao tác với vai trò hợp lệ, vai trò bị cấm và phiên bàn khác |
| Thanh toán | Không có hóa đơn trùng | Xử lý lại cùng thông báo xác nhận và đếm hóa đơn theo mã đơn |
| Khả dụng | Theo dõi được đơn sau khi mất kết nối | Tạm ngắt thiết bị bếp, tạo đơn, kết nối lại rồi đối chiếu danh sách |
| Khả năng sử dụng | Gọi món trong ít thao tác trên điện thoại | Đếm thao tác từ lúc chọn một món đến khi gửi đơn, kiểm tra bố cục ở khổ hẹp |

Đây là các tiêu chí đánh giá. Muốn kết luận đạt mục tiêu độ trễ cần công bố môi trường, số mẫu và đại lượng đo. Thời gian chạy hàm dự báo không đại diện cho thời gian từ lúc khách bấm gửi đến lúc bếp hiển thị.

<a id="chuong-2"></a>

# Chương 2. Phân tích, thiết kế và cài đặt

## 2.1. Kiến trúc tổng thể

Máy chủ Java 17 sử dụng Spring Boot và Spring JDBC. Maven đóng gói tệp HTML, CSS và JavaScript trong thư mục `frontend` vào tài nguyên tĩnh. Khách truy cập giao diện tại đường dẫn gốc. Nhân viên, bếp, quản lý và quản trị viên dùng giao diện vận hành tại `/ops`. Hai giao diện dùng chung máy chủ HTTP và cơ chế xác thực. Dịch vụ AI có tiến trình riêng để tách việc ước lượng mô hình khỏi giao dịch bán hàng.

```mermaid
flowchart TB
    subgraph Client["Trình duyệt"]
        Customer["Khách tại bàn"]
        Kitchen["Phục vụ và màn hình bếp"]
        Manager["Quản lý và quản trị"]
    end
    subgraph App["Spring Boot"]
        API["REST API và kiểm tra quyền"]
        SQL["Spring JDBC và giao dịch"]
        Relay["Bộ phát sự kiện"]
        WS["STOMP trên WebSocket"]
    end
    Customer <-->|JSON| API
    Kitchen <-->|JSON| API
    Manager <-->|JSON| API
    API --> SQL
    SQL <--> DB[("PostgreSQL hoặc H2 cục bộ")]
    DB -->|Outbox| Relay
    Relay --> WS
    Relay <--> Redis[("Redis tùy cấu hình")]
    API <--> Redis
    WS --> Customer
    WS --> Kitchen
    API <-->|HTTP nội bộ| AI["Gợi ý và dự báo Python"]
    API <--> Pay["VNPAY Sandbox"]
```

*Hình 2.1. Các thành phần và luồng dữ liệu chính. Đường nối VNPAY biểu diễn trao đổi nghiệp vụ, gồm chuyển hướng qua trình duyệt và thông báo kết quả từ cổng thanh toán.*

Trong chế độ cục bộ, cấu hình mặc định dùng H2 lưu trên đĩa với chế độ tương thích PostgreSQL. Khi triển khai bằng Docker Compose, cấu hình hướng đến PostgreSQL và Redis. Hai môi trường cần kiểm thử riêng, đặc biệt với khóa dòng, ngày giờ và truy vấn SQL. Ứng dụng Java sử dụng múi giờ `Asia/Ho_Chi_Minh`.

## 2.2. Thiết kế dữ liệu

```mermaid
erDiagram
    users o|--o{ orders : places
    users o|--o{ audit_logs : performs
    users o|--o{ order_status_history : changes
    dining_tables ||--o{ bookings : reserves
    dining_tables ||--o{ service_requests : requests
    dining_tables ||--o{ table_sessions : hosts
    table_sessions ||--o{ orders : groups
    orders ||--|{ order_items : contains
    order_items ||--o{ order_status_history : records
    orders ||--o| payments : settles
    orders ||--o| invoices : documents
    categories ||--o{ menu_items : contains
    menu_items ||--o{ order_items : identifies
    menu_items ||--o{ menu_item_ingredients : uses
    ingredients ||--o{ menu_item_ingredients : supplies
    ingredients ||--o{ inventory_transactions : records
    users o|--o{ recommendation_logs : receives
    menu_items ||--o{ recommendation_logs : suggests
    orders {
        bigint id PK
        bigint table_session_id FK
        bigint customer_id FK
        string status
        bigint final_amount
    }
    order_items {
        bigint id PK
        bigint order_id FK
        bigint menu_item_id FK
        int quantity
        bigint unit_price
        string status
        int version
    }
    payments {
        bigint id PK
        bigint order_id FK,UK
        string transaction_ref UK
        bigint amount
    }
    table_sessions {
        bigint id PK
        bigint table_id FK
        string session_token UK
        timestamp expires_at
    }
```

*Hình 2.2. Sơ đồ thực thể và quan hệ chính. Một đơn hợp lệ chứa ít nhất một dòng món theo kiểm tra của API. Khóa ngoại không tự buộc đơn phải có dòng món.*

Các bảng còn lại được truy xuất bằng khóa cấu hình, mã nghiệp vụ hoặc nội dung JSON. Bảng `settings` lưu mức VAT. Bảng `vouchers` lưu thời hạn, giá trị và số lượt đã dùng. Đơn hàng giữ mã voucher và số tiền đã giảm. Bảng `forecast_results` xác định chuỗi qua loại dự báo và mã đối tượng. Bảng `realtime_outbox` lưu loại sự kiện, nội dung, trạng thái phát, số lần thử và thời điểm phát. Cấu trúc đầy đủ nằm trong [lược đồ SQL](../backend/src/main/resources/schema.sql).

Tách `dining_tables` khỏi `table_sessions` giúp cùng một bàn phục vụ nhiều lượt khách. Mỗi phiên có thể chứa nhiều đơn gọi thêm. Cột `orders.customer_id` cho phép giá trị rỗng đối với khách vãng lai. Cột `order_items.name` và `unit_price` giữ thông tin khi bán, nhờ đó việc đổi tên, đổi giá hay ẩn món không làm mất dữ liệu trên đơn cũ.

Một món có thể sử dụng nhiều nguyên liệu và một nguyên liệu có thể xuất hiện trong nhiều món. Khóa ghép của `menu_item_ingredients` xác định duy nhất từng định lượng. Tiền được lưu theo đồng bằng số nguyên. Số lượng nguyên liệu có phần thập phân. Cần giữ cùng đơn vị khi khai báo định lượng, nhập kho và xuất kho. Ví dụ, với định lượng 120 g thịt bò cho một phần phở, hai phần cần 240 g kể cả khi chia thành hai dòng có ghi chú khác nhau.

## 2.3. Sơ đồ lớp và trách nhiệm

```mermaid
classDiagram
    class Access {
        issue()
        authenticate()
        require()
        owns()
    }
    class Db {
        rows()
        one()
        insert()
        update()
        audit()
        event()
    }
    class Cache {
        get()
        set()
        limit()
        invalidate()
    }
    class AuthApi {
        register()
        login()
    }
    class OrderApi {
        create()
        confirm()
        progress()
        detail()
        list()
    }
    class MenuApi {
        menu()
        create()
        edit()
        delete()
        discount()
    }
    class TableApi {
        active()
        assist()
    }
    AuthApi --> Access
    AuthApi --> Cache
    Access --> Db
    OrderApi --> Access
    OrderApi --> Db
    OrderApi --> Cache
    OrderApi --> MenuApi
    OrderApi --> TableApi
    MenuApi --> Db
    MenuApi --> Cache
    TableApi --> Db
    PaymentApi --> Db
    AdminApi --> Db
    AdminApi --> AiApi
    AiApi --> Db
    AiApi --> Cache
    Realtime --> Db
    Realtime --> Access
    Outbox --> Db
    Outbox --> Cache
```

*Hình 2.3. Các lớp và một số quan hệ phụ thuộc trong gói `vn.bepmoc`. Sơ đồ giản lược chữ ký hàm và các quan hệ dùng chung để dễ theo dõi.*

`Db` ánh xạ kết quả SQL thành `Row`, chuyển tên cột sang cách đặt tên thuộc tính Java và cung cấp hàm ghi nhật ký. Lớp `Access` kiểm tra định danh và quyền. `Cache` hỗ trợ lưu đệm có hạn sử dụng, xóa khóa sau khi giao dịch hoàn tất và giới hạn số yêu cầu theo phút. Khi tắt Redis, bộ đếm giới hạn yêu cầu hoạt động trong tiến trình. Thiết kế hiện tại đặt nhiều quy tắc nghiệp vụ trực tiếp trong các lớp API. Nếu bổ sung thêm kênh bán hàng, nên tách logic định giá và xử lý đơn để dùng lại.

## 2.4. Xác thực và phân quyền

Đăng ký công khai tạo tài khoản `CUSTOMER`. Mật khẩu được băm bằng BCrypt. Khi đăng nhập thành công, máy chủ cấp JWT có chữ ký HMAC-SHA256, thời hạn tám giờ, định danh người dùng và phiên bản xác thực. JWT là định dạng biểu diễn các thông tin xác nhận theo [RFC 7519](https://www.rfc-editor.org/info/rfc7519/). Lớp `Access` còn đối chiếu tài khoản đang hoạt động, vai trò hiện tại và phiên bản trong cơ sở dữ liệu.

Khách dùng tiêu đề `X-Table-Token` để gửi thông tin phiên bàn. Khi quét QR, trình duyệt có mã hợp lệ được dùng tiếp phiên hiện tại. Thiết bị chưa có mã được tạo phiên riêng, kể cả khi bàn đang có khách. Mỗi phiên có hạn bốn giờ. Khi Redis hoạt động, hệ thống lưu ánh xạ mã phiên và mã bàn trong 14.400 giây. Trước khi đặt món, máy chủ vẫn kiểm tra trạng thái mở và hạn dùng trong cơ sở dữ liệu. Với đơn gắn tài khoản, quyền xem của khách dựa trên mã khách hàng. Với đơn vãng lai, hệ thống đối chiếu mã phiên.

Người phục vụ có thể đặt trước một bàn trống nếu số khách không vượt quá sức chứa. Bàn chuyển ngay sang trạng thái đã đặt. Khi khách tới, nhân viên xác nhận khách đã nhận bàn. Khi kết thúc, chỉ có thể đóng bàn nếu tất cả đơn đã phục vụ và thanh toán xong. Thao tác này đóng các phiên còn mở của bàn, đánh dấu yêu cầu hỗ trợ đã xử lý và trả bàn về trạng thái trống.

Quản lý được tạo và sửa tài khoản nhân viên phục vụ và nhân viên bếp. Quản trị viên có thể phân các vai trò khác, xoay mã QR của bàn, thay đổi VAT, xem nhật ký và kiểm tra tình trạng dịch vụ. Khi cập nhật tài khoản, phiên bản xác thực tăng lên để máy chủ từ chối mã đăng nhập cũ ở lần kiểm tra tiếp theo.

## 2.5. Giao dịch đặt món và điều phối bếp

```mermaid
sequenceDiagram
    actor C as Khách
    participant API as Spring Boot
    participant DB as CSDL
    participant R as Bộ phát
    participant K as KDS
    C->>API: Quét QR và lấy phiên bàn
    API-->>C: Mã phiên và thông tin bàn
    C->>API: POST /api/orders
    API->>DB: Kiểm tra phiên, khóa món, tính giá
    alt Có dòng món không hợp lệ hoặc thiếu kho
        API->>DB: Hoàn tác giao dịch
        API-->>C: Báo nguyên nhân để sửa giỏ
    else Đủ điều kiện
        API->>DB: Lưu đơn, dòng món, xuất kho, lịch sử và outbox
        DB-->>API: Hoàn tất giao dịch
        API-->>C: Đơn hàng được tạo
        R->>DB: Đọc sự kiện chưa phát
        R-->>K: ORDER_CREATED qua STOMP
        K->>API: Lấy danh sách công việc
        API-->>K: Đơn, món và ghi chú
        K->>API: Cập nhật trạng thái kèm phiên bản
        API->>DB: Ghi trạng thái, lịch sử và sự kiện
        R->>DB: Đọc sự kiện tiếp theo
        R-->>C: ORDER_ITEM_STATUS_CHANGED
        C->>API: Lấy trạng thái mới của đơn
    end
```

*Hình 2.4. Trình tự chính từ khi gọi món đến lần cập nhật đầu tiên của bếp.*

`OrderApi.create` giới hạn 50 dòng cho một giỏ, mỗi dòng từ 1 đến 50 phần và ghi chú dài tối đa 300 ký tự. Máy chủ đọc giá tại cơ sở dữ liệu, khóa các món theo thứ tự mã tăng dần và cộng gộp nguyên liệu theo mã. Khi xuất kho, điều kiện cập nhật yêu cầu số lượng tồn đủ để trừ. Một lỗi ở bước này làm giao dịch hoàn tác, gồm cả số phần và lượt ưu đãi đã trừ trước đó. Đây là ứng dụng của tính nguyên tử trong [giao dịch cơ sở dữ liệu](https://www.postgresql.org/docs/current/tutorial-transactions.html).

Giá trị `confirmed` ghi nhận việc xác nhận đơn. Dòng món đi theo thứ tự `PENDING → PREPARING → READY → SERVED`. Máy chủ khóa đơn khi tổng hợp trạng thái, kiểm tra bước chuyển và chỉ cập nhật khi `version` trùng với dữ liệu hiện tại. Mỗi lần thành công tăng phiên bản lên một. Nếu có yêu cầu cũ hoặc bỏ bước, máy chủ trả HTTP 409. Trạng thái chung lấy theo dòng chậm nhất. Ví dụ, một phần phở đã phục vụ và một phần đang làm thì đơn vẫn ở bước đang làm.

Sự kiện nằm trong cùng giao dịch với đơn theo [mẫu Transactional Outbox](https://microservices.io/patterns/data/transactional-outbox.html). Bộ phát đọc bản ghi đã lưu và chuyển thông báo đến thiết bị qua [STOMP trên WebSocket](https://docs.spring.io/spring-framework/reference/web/websocket/stomp.html). Dữ liệu sự kiện gồm loại thay đổi, mã bàn và mã đơn. Trình duyệt có thể lấy trạng thái mới theo thông báo. Việc đọc hàng đợi định kỳ diễn ra phía máy chủ.

Lớp `Outbox` chờ mặc định 120 ms giữa hai lần xử lý, lấy tối đa 64 bản ghi theo mã tăng dần, bỏ qua các dòng đang bị khóa. Nếu gặp lỗi, bộ phát tăng số lần thử và dừng lô hiện tại. Khi Redis bật, kênh `bepmoc.live` phân phối sự kiện đến các tiến trình đang lắng nghe. Khi Redis tắt, thông báo đi thẳng đến bộ môi giới STOMP của ứng dụng. Thiết bị đăng ký nhận thông tin tại `/ws`. Máy chủ kiểm tra quyền đăng ký từng kênh bếp, đơn hoặc bàn.

Trạng thái đã phát trong outbox xác nhận công việc của bộ phát. Nó không chứng minh mọi màn hình đã nhận thông báo. [Redis Pub/Sub](https://redis.io/docs/latest/develop/pubsub/) có thể bỏ lỡ thông báo khi thiết bị nhận mất kết nối. Ngược lại, gửi thành công rồi lỗi trước khi ghi trạng thái có thể dẫn đến phát lặp. Cần kiểm tra việc đồng bộ lại từ cơ sở dữ liệu khi kết nối được phục hồi.

## 2.6. Mô hình gợi ý món

### Biểu diễn đầu vào

Dịch vụ `POST /recommend` nhận danh sách món, lịch sử dòng đơn và ngữ cảnh xem món. Mỗi món được biểu diễn bằng một véc-tơ. Giá trị ở mỗi vị trí là tổng số phần một khách đã mua. Một giỏ vãng lai có định danh riêng để tránh gộp sở thích của những người không liên quan. Các món đã ngừng bán có thể được loại khỏi tập ứng viên ngay khi tạo yêu cầu.

Cách biểu diễn trên vận dụng [lọc cộng tác](https://developers.google.com/machine-learning/recommendation/collaborative/basics). Hai món có nhiều khách cùng mua theo tỷ lệ tương tự sẽ có độ tương đồng cosine cao. Thành phần [lọc theo nội dung](https://developers.google.com/machine-learning/recommendation/content-based/basics) bổ sung danh mục và mức giá để món mới vẫn có cơ hội xuất hiện.

### Tính điểm

Với hai món khác nhau i và j, đặt C là cosine của hai véc-tơ, D bằng 1 nếu cùng danh mục và bằng 0 nếu khác danh mục. Đặt P bằng một trừ đi chênh lệch giá tuyệt đối chia cho giá lớn hơn, với mẫu số tối thiểu là 1 đồng.

```text
S(i,j) = 0,55 × C + 0,35 × D + 0,10 × P
S(i,i) = 0,65
```

Khi một véc-tơ chưa có lịch sử, thành phần cosine bằng 0. Hệ số riêng cho cùng một món cho phép khách gọi lại món quen. Trọng số sở thích của một món bằng logarit tự nhiên của một cộng số lượng đã mua, cộng 1,5 cho mỗi lượt xem nằm trong 10 lượt gần nhất. Hệ thống giữ tối đa 10 món có trọng số cao nhất làm hồ sơ. Độ phù hợp của ứng viên là trung bình có trọng số của S giữa ứng viên và hồ sơ.

Độ phổ biến của món bằng `ln(1 + số phần bán)` chia cho giá trị lớn nhất tương ứng trên thực đơn. Điểm cuối gồm 80% độ phù hợp và 20% độ phổ biến. Khi hồ sơ trống, hệ thống dùng độ phổ biến. Nếu vẫn bằng điểm, ưu tiên mã món nhỏ hơn để thứ tự có thể tái hiện. Các trọng số là lựa chọn thử nghiệm, chưa được tối ưu trên dữ liệu nhà hàng. Phiên bản `item-cosine-content-v1` trả mã món và điểm trong khoảng từ 0 đến 1. Điểm phục vụ xếp hạng, không biểu thị xác suất khách sẽ mua.

## 2.7. Mô hình dự báo doanh thu và nhu cầu

`POST /forecast` nhận chuỗi theo ngày gồm doanh thu, số phần từng món và số lượng từng nguyên liệu. Mỗi đại lượng được dự báo riêng. Dữ liệu đầu vào cần phân biệt ngày đóng cửa với ngày mất dữ liệu, vì dịch vụ hiện gán giá trị 0 cho các ngày trống giữa hai mốc. Khoảng dự báo mặc định là 7 ngày và tối đa 30 ngày.

Khi có ít hơn 7 ngày, mô hình dùng trung bình lịch sử. Với 7 đến 13 ngày, hệ thống lặp lại tuần gần nhất. Từ 14 ngày, phiên bản `sarima-100-010-7-v1` dùng mô hình [ARIMA theo mùa](https://otexts.com/fpp3/arima.html) bậc (1,0,0)(0,1,0) với chu kỳ 7. Ký hiệu y(t) là giá trị quan sát ở ngày t, z(t) là chênh lệch giữa ngày đó và cùng thứ tuần trước.

```text
z(t) = y(t) − y(t−7)
z(t) = a + b × z(t−1) + e(t)
ŷ(t) = max(0, y(t−7) + a + b × z(t−1))
```

Hệ số a và b được ước lượng bằng bình phương tối thiểu trên các cặp sai phân liên tiếp. Hệ số b được giới hạn trong khoảng từ −0,95 đến 0,95 và a được tính lại theo trung bình mẫu. Nếu biến giải thích không đổi, hệ thống dùng b bằng 0. Từ ngày thứ hai trở đi, phép tính sử dụng giá trị dự báo trước đó khi chưa có quan sát mới. Kết quả doanh thu làm tròn đến đồng, số lượng món và nguyên liệu đến ba chữ số thập phân.

Với ngày dự báo thứ h, biên độ tham khảo là `1,96 × RMSE × √h`. RMSE lấy từ kiểm tra dự báo trước một ngày. Khi chưa đủ mẫu, mô hình thay bằng độ lệch chuẩn lịch sử. Cận dưới được giới hạn ở 0. Đây là khoảng tham khảo phục vụ quan sát biến động. Muốn gán độ tin cậy 95% cần kiểm tra tỷ lệ bao phủ thực tế theo từng khoảng dự báo.

## 2.8. Tính tiền và đối soát thanh toán

Mã giảm giá được kiểm tra khi tạo đơn theo thời hạn, số lượt còn lại và tổng tiền tối thiểu. Giao dịch đặt món khóa bản ghi voucher trước khi tăng số lượt sử dụng. Gọi T là tổng đơn giá nhân số lượng, d là tỷ lệ giảm giá và r là mức VAT cấu hình, đều tính theo phần trăm. Máy chủ tính từng bước và làm tròn đến đồng.

```text
Tiền giảm  = round(T × d / 100)
VAT        = round((T − Tiền giảm) × r / 100)
Thanh toán = T − Tiền giảm + VAT
```

Với dữ liệu mẫu, hai phần phở bò tái chín giá 69.000 đồng mỗi phần có tổng 138.000 đồng. Voucher `MOC10` giảm 13.800 đồng. Mức VAT mô phỏng 8% trên phần còn lại tương ứng 9.936 đồng. Khách thanh toán **134.136 đồng**. Giá trị 8% chỉ là cấu hình minh họa trong dữ liệu mẫu.

```mermaid
flowchart TD
    Start([Yêu cầu thanh toán]) --> Own{"Được phép và chưa trả tiền?"}
    Own -->|Không| Refuse([Từ chối])
    Own -->|Có| Create["Khóa đơn và tạo hoặc dùng lại giao dịch"]
    Create --> Method{"Phương thức"}
    Method -->|DEMO| Local["Xác nhận mô phỏng nội bộ"]
    Method -->|VNPAY| Sign["Ký yêu cầu và chuyển đến Sandbox"]
    Sign --> IPN["Nhận thông báo từ cổng thanh toán"]
    IPN --> Check{"Đúng chữ ký, mã và số tiền?"}
    Check -->|Không| Error([Phản hồi lỗi])
    Check -->|Có| Fresh{"Giao dịch đang chờ?"}
    Fresh -->|Không| Duplicate([Đã xử lý])
    Fresh -->|Có| Success{"Thanh toán thành công?"}
    Success -->|Không| Failed([Ghi nhận thất bại])
    Success -->|Có| Settle["Đánh dấu đã trả tiền và tạo hóa đơn"]
    Local --> Settle
    Settle --> Event["Ghi nhật ký và sự kiện thanh toán"]
    Event --> State{"Đã phục vụ hết món?"}
    State -->|Có| Paid([Đơn hoàn tất])
    State -->|Chưa| Continue([Tiếp tục theo dõi bếp])
```

*Hình 2.5. Sơ đồ hoạt động thanh toán với hai phương thức thử nghiệm.*

Theo [đặc tả kỹ thuật VNPAY 2.1.0](https://sandbox.vnpayment.vn/apis/files/VNPAY%20Payment%20Gateway_Techspec%202.1.0-VN.pdf), giao dịch có mã tham chiếu và mã kiểm tra toàn vẹn. Trong `PaymentApi`, máy chủ ký yêu cầu bằng HMAC-SHA512. Thông báo kết quả IPN đi tới `/api/payments/callback`. Máy chủ kiểm tra chữ ký, mã đơn vị, tham chiếu, số tiền và trạng thái. Chỉ khi cả hai trường mã kết quả và trạng thái giao dịch bằng `00` mới xác nhận thanh toán thành công. Đường dẫn `/api/payments/return` đưa trình duyệt quay lại giao diện sau khi kiểm tra chữ ký.

Mỗi đơn có tối đa một dòng thanh toán và một hóa đơn theo ràng buộc duy nhất. Máy chủ khóa bản ghi khi xử lý thông báo và kiểm tra trạng thái đang chờ. Nếu cổng gửi lại kết quả đã xử lý, máy chủ phản hồi mã `02` và giữ nguyên hóa đơn. Khi khách thanh toán trước, bếp vẫn thấy đơn cho đến lúc món cuối cùng được phục vụ. Chế độ `DEMO` thực hiện xác nhận nội bộ, không trừ tiền và không liên hệ VNPAY.

## 2.9. Tích hợp dịch vụ AI và báo cáo quản lý

Lớp [AiApi](../backend/src/main/java/vn/bepmoc/AiApi.java) truy xuất dữ liệu bán hàng và gửi yêu cầu JSON qua HTTP nội bộ. Đối với gợi ý, lớp này lấy mã khách từ thông tin đăng nhập, lọc món còn bán và còn phần, sau đó gửi tối đa 4.000 dòng đơn hàng gần nhất. Khi bật Redis, kết quả được lưu tối đa 60 giây theo khách, lượt xem và danh sách món. Bảng `recommendation_logs` ghi lại mã món, điểm, ngữ cảnh và phiên bản mô hình.

Nếu dịch vụ gợi ý không phản hồi, máy chủ dùng truy vấn SQL lấy bốn món bán nhiều nhất còn phục vụ được. Phiên bản `popular-fallback` trả số lượng đã bán làm điểm. Do thang điểm khác nhau, cần tách phiên bản khi phân tích điểm gợi ý. Số lần xuất hiện trong nhật ký biểu thị số lần hệ thống trả về món đó, chưa phản ánh số lần khách chọn mua.

Khi quản lý yêu cầu dự báo, máy chủ tính doanh thu và số phần đã bán theo ngày lập hóa đơn trong 84 ngày đã kết thúc, loại trừ ngày hiện tại. Lượng nguyên liệu được suy ra bằng cách nhân số phần bán với định lượng trong công thức hiện có. Dịch vụ dự báo bảy ngày tính từ hôm nay. Máy chủ lưu dự báo vào `forecast_results` cùng phiên bản và có thể lưu đệm một giờ trong Redis. Nếu không có kết quả lưu đệm và dịch vụ ngừng hoạt động, API trả HTTP 503.

<a id="chuong-3"></a>

# Chương 3. Thử nghiệm và đánh giá

## 3.1. Môi trường và dữ liệu

Hai bộ dữ liệu mô phỏng có mục đích riêng.

| Đặc điểm | Dữ liệu khởi tạo ứng dụng | Dữ liệu đánh giá thuật toán |
| --- | --- | --- |
| Nguồn | [Seed.java](../backend/src/main/java/vn/bepmoc/Seed.java) | [evaluate.py](../ai-service/evaluate.py) |
| Mục đích | Minh họa thao tác và biểu đồ | So sánh mô hình trên cùng dữ liệu |
| Thời gian | 84 ngày trước ngày tạo cơ sở dữ liệu | 84 ngày từ 05/01/2026 |
| Thực đơn | 16 món thuộc 6 nhóm | 20 món thuộc 4 nhóm |
| Khách hàng | 12 hồ sơ mẫu bị vô hiệu hóa | 80 mã khách có thể xuất hiện và khách vãng lai |
| Số đơn | Phụ thuộc lịch khởi tạo | 3.191 đơn, mỗi đơn hai món khác nhau |

Bản mẫu ứng dụng còn có 12 bàn ở ba khu vực, 12 nguyên liệu, các tài khoản trình diễn và một voucher. Trong phép đo thuật toán, bộ sinh số giả ngẫu nhiên của Python dùng hạt giống 24. Số lượt khách có xu hướng tăng dần và cao hơn vào cuối tuần. Khoảng một phần tư số lượt không có tài khoản. Khi khách có tài khoản, bộ sinh dữ liệu ưu tiên danh mục quen thuộc với xác suất 80%. Thiết kế này chủ động tạo tín hiệu sở thích và chu kỳ tuần. Kết quả đánh giá dưới đây không phải số liệu hiển thị sẵn trên dashboard.

## 3.2. Kiểm thử mô-đun AI

Bộ kiểm thử [test_models.py](../ai-service/test_models.py) chạy bằng Python 3.12. Mười ca kiểm thử đều đạt khi chạy lệnh ở Phụ lục B.

| Nhóm | Số ca đạt | Trường hợp đã kiểm tra |
| --- | ---: | --- |
| Xếp hạng món | 4/4 | Khách mới, lượt xem và lịch sử, tách giỏ vãng lai, chia mẫu theo thời gian |
| Dự báo | 4/4 | Xu hướng và mùa tuần, ngày thiếu và doanh thu 0, sai số kiểm tra, đầu vào không hợp lệ |
| HTTP | 2/2 | Phiên bản và phản hồi thành công của ba đường dẫn, lỗi 400 và 404 |

Các kiểm thử HTTP khởi động máy chủ Python tại cổng trống trên giao diện cục bộ và đóng máy chủ sau khi chạy xong. Phạm vi kiểm thử này chỉ bao gồm dịch vụ AI. [Biên bản kiểm thử hệ thống](TESTING.md) trình bày riêng các phép kiểm tra tích hợp.

## 3.3. Đánh giá gợi ý món

Các đơn được sắp theo mã tăng dần. Dịch vụ giữ lại 20% số giỏ mới nhất, tối đa 50 giỏ. Với bộ dữ liệu này, mô hình học từ 3.141 đơn đầu và đánh giá trên 50 đơn cuối. Hai phương pháp cùng dùng tập huấn luyện ấy. Dữ liệu kiểm tra không được dùng để tính độ phổ biến hoặc mức tương đồng. Tại mỗi giỏ, mô hình chỉ biết lịch sử cũ của khách và không dùng lượt xem của ngày kiểm tra.

Với giỏ B và tập gợi ý R có bốn phần tử, Precision@4 bằng số phần tử chung chia cho 4. Recall@4 bằng số phần tử chung chia cho số món khác nhau trong B. Báo cáo lấy trung bình theo giỏ. Mỗi giỏ thử có hai món, nên tổng số gợi ý là 200 và tổng số món cần tìm là 100.

| Phương pháp | Số lượt trúng | Precision@4 | Recall@4 |
| --- | ---: | ---: | ---: |
| Bốn món bán chạy nhất | 19 | 9,5% | 19% |
| Lọc cộng tác kết hợp danh mục, giá và độ phổ biến | 48 | 24% | 48% |

Trong 50 giỏ, phương pháp kết hợp tìm thêm 29 lượt món phù hợp. Precision tăng 14,5 điểm phần trăm và Recall tăng 29 điểm phần trăm. Vì mọi giỏ đều có hai món cùng danh mục, cấu trúc dữ liệu thuận lợi cho phương pháp dùng sở thích theo nhóm. Muốn đánh giá độ hữu ích trong thực tế cần bổ sung giỏ có món chính, đồ uống và tráng miệng cùng xuất hiện, đồng thời đo riêng khách mới và khách quay lại.

## 3.4. Đánh giá dự báo doanh thu

Phép đo áp dụng [kiểm tra theo mốc thời gian dịch chuyển](https://otexts.com/fpp3/toolbox.html). Với mỗi ngày trong 14 ngày cuối, mô hình chỉ nhận các ngày trước đó và dự báo ngày kế tiếp. Sau mỗi lần, mốc cuối của tập huấn luyện tăng thêm một ngày. Mốc so sánh dùng doanh thu cùng thứ của tuần trước. Đặt e là chênh lệch giữa dự báo và doanh thu quan sát y.

```text
RMSE = √(trung bình của e²)
MAPE = 100 × trung bình của |e/y| trên các ngày có y khác 0
```

RMSE cùng đơn vị với doanh thu và nhạy với các sai số lớn. MAPE cho biết độ lớn sai số tương đối. Khi tất cả doanh thu quan sát đều bằng 0, dịch vụ trả `null` cho MAPE vì phép chia không xác định.

| Phương pháp | MAPE | RMSE |
| --- | ---: | ---: |
| Doanh thu cùng thứ tuần trước | 7,42% | 410.032,75 đồng |
| ARIMA theo mùa tuần | 6,64% | 382.694,27 đồng |

Trên 14 ngày kiểm tra, MAPE giảm 0,78 điểm phần trăm và RMSE giảm 27.338,48 đồng. Cả 14 ngày có doanh thu dương. Kết quả này chỉ đánh giá doanh thu trước một ngày. Độ chính xác cho cả tuần và sai số theo từng món hoặc nguyên liệu cần được đo riêng trước khi dùng dự báo để quyết định lượng mua.

## 3.5. Hiệu năng và kiểm tra tích hợp

Trên máy Windows với Python 3.12, mỗi hàm được gọi 15 lần liên tiếp trên cùng bộ dữ liệu. Trung vị của lần đo đầu là 46,99 ms cho xếp hạng và 3,39 ms cho dự báo. Khi chạy lại, hai giá trị lần lượt là 50,02 ms và 3,28 ms. Các chỉ số Precision, Recall, MAPE và RMSE không thay đổi. Thời gian đo chưa gồm truyền HTTP, đọc lịch sử, lưu dự báo và cập nhật giao diện.

Để đối chiếu quy trình đầu cuối, có thể dùng đơn phở tại mục 2.8 trên cơ sở dữ liệu mẫu mới khởi tạo. Chỉ thực hiện giao dịch này trong thời gian đo. Ghi trước số liệu tồn kho và doanh thu ngày hiện tại, sau đó đối chiếu với các giá trị kỳ vọng dưới đây.

| Mốc kiểm tra | Giá trị kỳ vọng |
| --- | --- |
| Tạo đơn | Tổng hai phần phở 138.000 đồng, giảm 13.800 đồng, VAT 9.936 đồng |
| Kiểm tra kho | Giảm hai phần phở và 240 g thịt bò, có tham chiếu mã đơn |
| Màn hình bếp | Hiện đúng số bàn, số lượng và ghi chú |
| Thay đổi tiến độ | Mỗi bước làm tăng phiên bản dòng món, có lịch sử tương ứng |
| Thanh toán mô phỏng | Một hóa đơn 134.136 đồng, mã bắt đầu bằng `BM-` |
| Báo cáo cùng ngày | Doanh thu tăng 134.136 đồng, số hóa đơn tăng một |
| Đóng bàn | Chỉ thành công sau khi phục vụ đủ món và hoàn tất thanh toán |

Báo cáo quản lý sử dụng ngày phát hành hóa đơn để cộng doanh thu, hiển thị số đơn, kỳ liền trước cùng độ dài và tối đa tám món bán nhiều theo số lượng. Vì còn các đơn có thể thanh toán trước khi được phục vụ, số hóa đơn trong kỳ có thể khác số đơn đã rời hàng chờ bếp. Khi đối chiếu cần lưu lại mã đơn và mã hóa đơn.

Kịch bản trên xác định giá trị kỳ vọng. Kết quả chạy API, kết nối thời gian thực và mức độ bao phủ của các phép thử được ghi tại [tài liệu kiểm thử](TESTING.md). Chỉ nên kết luận đạt ngưỡng 500 ms hoặc 1 giây cho đúng môi trường và tải đã đo. Thanh toán VNPAY Sandbox còn cần thông tin đơn vị thử nghiệm và đường dẫn IPN mà cổng thanh toán truy cập được.

## 3.6. Giới hạn của bản thử nghiệm

- Mỗi bàn đang được giữ ngay khi lập lịch đặt trước. Việc khai thác nhiều khung giờ cho cùng bàn cần cơ chế quản lý khoảng thời gian và xử lý khách đến muộn.
- Định lượng mẫu chỉ đại diện một số nguyên liệu chính. Chưa thể suy ra chi phí thực tế hay hao hụt chế biến từ số liệu kho này.
- Một lần phát thành công chưa bảo đảm mọi thiết bị đã hiển thị. Hệ thống cần đo riêng độ trễ mạng và thời gian dựng lại màn hình sau khi nhận sự kiện.
- Một bản ghi thanh toán trên mỗi đơn phù hợp với kịch bản trả một lần. Chia hóa đơn, hoàn một phần và đối soát các lần thử thanh toán cần mô hình giao dịch chi tiết hơn.
- Mô hình chưa sử dụng biến ngày lễ, khuyến mãi hay thời gian hết hàng. Những yếu tố này có thể làm sai lệch nhu cầu quan sát.
- Bản chạy cục bộ ưu tiên môi trường học tập. Khi thử nghiệm qua mạng cần cấu hình HTTPS, tài khoản riêng, khóa ký riêng và giới hạn truy cập dịch vụ nội bộ.

<a id="ket-luan"></a>

# Kết luận và hướng phát triển

Đồ án xây dựng một chuỗi xử lý từ phiên QR đến đơn hàng, tiến độ món, thanh toán và báo cáo. Thiết kế lưu đơn và sự kiện trong cùng giao dịch giúp phục hồi công việc phát thông báo khi có lỗi. Phiên bản dòng món giúp phát hiện hai thiết bị cùng cập nhật một bước. Hóa đơn cung cấp căn cứ đối chiếu doanh thu khi giá thực đơn hoặc trạng thái bếp thay đổi.

Trong thí nghiệm mô phỏng, cách xếp hạng kết hợp tìm được 48 trong 100 lượt món ở 50 giỏ kiểm tra. Danh sách bốn món phổ biến tìm được 19 lượt. Mô hình chuỗi thời gian giảm MAPE từ 7,42% xuống 6,64% khi dự báo trước một ngày. Các kết quả trả lời câu hỏi về khả năng khai thác tín hiệu sở thích và chu kỳ tuần có trong bộ dữ liệu thử.

Bước tiếp theo là thử nghiệm tại một cơ sở với dữ liệu đã loại bỏ thông tin nhận dạng, đánh giá theo từng nhóm khách và ghi nhận sự khác biệt giữa nhu cầu và số phần thực bán. Về vận hành, cần tập trung kiểm tra mất kết nối, đối soát thanh toán với cổng thử nghiệm và đo phân vị độ trễ khi nhiều bàn tạo đơn đồng thời. Khi đủ dữ liệu, nên so sánh dự báo bảy ngày theo từng nguyên liệu với mức tiêu thụ thực tế và kiểm tra tỷ lệ bao phủ của khoảng dự báo.

<a id="tham-khao"></a>

# Tài liệu tham khảo

1. PostgreSQL Global Development Group. [Transactions](https://www.postgresql.org/docs/current/tutorial-transactions.html). PostgreSQL Documentation.
2. Spring Framework. [STOMP](https://docs.spring.io/spring-framework/reference/web/websocket/stomp.html). Spring Framework Reference Documentation.
3. Chris Richardson. [Transactional Outbox](https://microservices.io/patterns/data/transactional-outbox.html). Microservices Patterns.
4. Redis. [Redis Pub/Sub](https://redis.io/docs/latest/develop/pubsub/). Redis Documentation.
5. M. Jones, J. Bradley và N. Sakimura. [JSON Web Token (JWT), RFC 7519](https://www.rfc-editor.org/info/rfc7519/). IETF, 2015.
6. VNPAY. [Tài liệu đặc tả kỹ thuật kết nối Merchant TMĐT, Cổng thanh toán VNPAY v2.1.0](https://sandbox.vnpayment.vn/apis/files/VNPAY%20Payment%20Gateway_Techspec%202.1.0-VN.pdf).
7. Google for Developers. [Collaborative filtering](https://developers.google.com/machine-learning/recommendation/collaborative/basics) và [Content-based filtering](https://developers.google.com/machine-learning/recommendation/content-based/basics). Recommendation Systems.
8. R. J. Hyndman và G. Athanasopoulos. *Forecasting: Principles and Practice*, OTexts. [Chương 5 về phương pháp đánh giá](https://otexts.com/fpp3/toolbox.html) và [Chương 9 về mô hình ARIMA](https://otexts.com/fpp3/arima.html).

<a id="phu-luc"></a>

# Phụ lục

## A. Thuật ngữ dùng trong báo cáo

| Thuật ngữ | Diễn giải |
| --- | --- |
| KDS | Kitchen Display System, màn hình hiển thị công việc tại bếp |
| REST | Kiểu kiến trúc trao đổi tài nguyên qua các giao diện thống nhất |
| STOMP | Giao thức nhắn tin dùng khung văn bản, sử dụng trên WebSocket trong đồ án |
| JWT | JSON Web Token, thông tin xác nhận có chữ ký trong ứng dụng |
| RBAC | Kiểm soát quyền truy cập theo vai trò |
| IPN | Thông báo kết quả giao dịch từ cổng thanh toán về máy chủ |
| VAT | Thuế giá trị gia tăng, dùng mức cấu hình thử nghiệm |
| RMSE | Căn bậc hai của trung bình bình phương sai số |
| MAPE | Trung bình phần trăm sai số tuyệt đối |

## B. Tái hiện thí nghiệm

Tại thư mục gốc, dùng Python 3.12 và lần lượt chạy hai lệnh sau. Các lệnh hoạt động độc lập với dữ liệu nhà hàng.

```powershell
python -B -m unittest discover -s ai-service -v
python -B ai-service/evaluate.py
```

Lệnh đầu thực hiện kiểm thử mô hình và HTTP. Lệnh sau sinh lại bộ dữ liệu, in số đơn, chỉ số của từng phương pháp cùng thời gian trung vị. [Tài liệu dịch vụ AI](../ai-service/README.md) mô tả định dạng yêu cầu, giới hạn đầu vào và cách chạy máy chủ Python.

## C. Trình tự trình diễn

1. Khởi động theo [hướng dẫn dự án](../README.md), bật chế độ dữ liệu mẫu và mở hai cửa sổ trình duyệt độc lập.
2. Mở giao diện vận hành ở `/ops` bằng tài khoản bếp. Ghi nhận các đơn đang chờ.
3. Truy cập đường dẫn QR của bàn 01 tại `/?table=BAN01`. Chọn hai phần phở bò tái chín, thêm ghi chú, nhập mã `MOC10` và gửi đơn.
4. Trên màn hình bếp, kiểm tra số bàn, ghi chú và cập nhật lần lượt từng bước. Đối chiếu tiến độ ở cửa sổ khách.
5. Xác nhận giao dịch mô phỏng và kiểm tra hóa đơn theo mục 3.5. Đăng nhập vai trò quản lý để xem doanh thu, kho và biểu đồ dự báo.
6. Thực hiện thao tác đóng bàn bằng tài khoản có quyền phục vụ. Kiểm tra trạng thái bàn và lịch sử đơn.

## D. Tài liệu kỹ thuật đi kèm

| Tài liệu | Nội dung phục vụ đối chiếu |
| --- | --- |
| [API và kênh sự kiện](API.md) | Đường dẫn, dữ liệu, quyền truy cập và phương thức |
| [Kiểm thử](TESTING.md) | Môi trường, thao tác tái hiện và kết quả tích hợp |
| [Cấu hình ứng dụng](../backend/src/main/resources/application.yml) | Biến môi trường và kết nối dịch vụ |
| [Lược đồ cơ sở dữ liệu](../backend/src/main/resources/schema.sql) | Khóa, ràng buộc, kiểu dữ liệu và chỉ mục |
| [Mã nguồn dịch vụ AI](../ai-service/) | Thuật toán, kiểm thử và chương trình đánh giá |

## E. Kế hoạch thực hiện dự kiến

| Tuần | Trọng tâm | Đầu ra cần rà soát |
| --- | --- | --- |
| 1 | Phân tích phục vụ tại bàn | Ca sử dụng và tiêu chí nghiệm thu |
| 2 | Thiết kế kiến trúc và dữ liệu | Sơ đồ, lược đồ SQL và giao diện API |
| 3 | Xây dựng máy chủ và sự kiện | Phân quyền, đặt món, cập nhật bếp |
| 4 | Xây dựng dịch vụ AI | Mô hình, bộ dữ liệu và phép đo |
| 5 | Tích hợp giao diện và thanh toán | Kịch bản phục vụ đầu cuối |
| 6 | Kiểm tra chức năng và hiệu năng | Kết quả kiểm thử, giới hạn và lỗi cần xử lý |
| 7 | Hoàn thiện đóng gói | Hướng dẫn triển khai và dữ liệu trình diễn |
| 8 | Hoàn thiện báo cáo và bảo vệ | Báo cáo, đối chiếu tiêu chí và trình diễn |



