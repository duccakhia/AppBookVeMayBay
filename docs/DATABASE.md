# Cơ sở dữ liệu SkyTrip

Ứng dụng dùng Room 2.8.4 trên SQLite cục bộ. Schema hiện tại là version 3 và được định nghĩa trong các entity Room; Room tạo DAO, quản lý transaction, theo dõi thay đổi cho Flow và chạy migration. Các script trong [`database/`](database/) chỉ mô tả schema tương đương để tham khảo, không khởi tạo dịch vụ SQL riêng.

## Bảng

| Bảng | Mục đích | Khóa chính | Ràng buộc và chỉ mục |
| --- | --- | --- | --- |
| `accounts` | Hồ sơ tài khoản và thông tin xác thực PBKDF2 | `id` INTEGER, tự tăng | Email và điện thoại có unique index. `role` mặc định `USER`. `secret` là hash kèm salt, không phải mật khẩu gốc. |
| `passengers` | Danh bạ hành khách thuộc tài khoản | `id` INTEGER, tự tăng | `owner` tham chiếu `accounts.id`, xóa tài khoản sẽ cascade; index trên `owner`. |
| `bookings` | Đơn đặt vé, trạng thái và payload vé | `code` TEXT | `owner` tham chiếu `accounts.id`; `attempt` có unique index để chống tạo đơn lặp; index trên `owner`. |
| `alerts` | Thông báo gắn với tài khoản | `id` TEXT | `owner` tham chiếu `accounts.id`; index trên `owner`. |
| `airports` | Danh mục sân bay IATA | `code` TEXT | Mã IATA là khóa chính. |
| `airlines` | Danh mục hãng bay | `code` TEXT | Mã hãng là khóa chính. |
| `routes` | Tuyến giữa hai sân bay | `id` INTEGER, tự tăng | Unique `(fromCode,toCode)`; khóa ngoại sân bay dùng RESTRICT. |
| `managed_flights` | Lịch bay do Admin tạo | `id` INTEGER, tự tăng | Unique `(flightNumber,departure)`; hãng/tuyến dùng RESTRICT. |
| `activity_logs` | Nhật ký hành động quản trị | `id` INTEGER, tự tăng | Actor có thể NULL; xóa tài khoản giữ log bằng `SET NULL`. |

Các trường không được ghi chú dưới đây dùng SQLite `TEXT` hoặc `INTEGER` tương ứng với tên và dữ liệu: `accounts.name`, `email`, `phone`, `secret`, `birth`, `gender`, `nationality`, `avatar`, `role`; `passengers.owner`, `name`, `birth`, `gender`, `nationality`, `documentType`, `document`; `bookings.owner`, `attempt`, `status`, `createdAt`, `payload`; `alerts.owner`, `type`, `title`, `message`, `time`, `bookingCode`, `coupon`. `bookingCode` và `coupon` có thể NULL. `payload` là JSON của vé/đơn trong phiên bản hiện tại.

## Khóa và quan hệ

- Primary Key xác định duy nhất mỗi tài khoản, hành khách, thông báo và đơn.
- Foreign Key đảm bảo owner của hành khách, đơn đặt vé và thông báo trỏ tới tài khoản còn tồn tại. Ba quan hệ đều là 1-N, với `ON DELETE CASCADE`.
- Email, số điện thoại và mã lần đặt (`attempt`) không được trùng. `code` là khóa chính của booking.
- DAO phía người dùng truy vấn theo owner. Repository đối chiếu owner với phiên DataStore hiện tại; chức năng admin còn đọc role trực tiếp từ Room.

## Migration và bảo toàn dữ liệu

`MIGRATION_1_2` thêm role và khóa ngoại cho các bảng con, sao chép nguyên dữ liệu, dừng an toàn nếu phát hiện hàng mồ côi. `MIGRATION_2_3` thêm trạng thái tài khoản và bảng danh mục bay/nhật ký, giữ booking hiện hữu, khởi tạo sân bay/hãng mẫu, rồi nâng tài khoản demo cũ thành SUPER_ADMIN. Không dùng destructive migration. Tài khoản demo mới được tạo idempotent khi khởi động và dùng hash PBKDF2.

Room bật kiểm tra khóa ngoại trên kết nối SQLite. Tài liệu schema đã export từ Room ở [`app/schemas/com.ute.skytrip.data.SkyDatabase/3.json`](../app/schemas/com.ute.skytrip.data.SkyDatabase/3.json).

Thanh toán vẫn là mô phỏng. Chưa có bảng giao dịch riêng: doanh thu dashboard được tính từ payload đơn ở trạng thái `CONFIRMED`, vì vậy đây không phải đối soát ngân hàng.

## Giới hạn

Đây là lưu trữ SQLite cục bộ và phân quyền trong ứng dụng. Người có thể sửa APK hoặc truy cập dữ liệu thiết bị có thể vượt qua giới hạn này; nó không thay thế xác thực/phân quyền ở máy chủ. Dữ liệu chuyến bay và thanh toán vẫn là mô phỏng.
