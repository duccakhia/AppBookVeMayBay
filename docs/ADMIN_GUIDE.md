# Hướng dẫn Admin SkyTrip

1. Mở **Tài khoản → Đăng nhập** bằng `demo@skytrip.vn` / `SkyTrip123`; OTP mô phỏng là `123456`. Tài khoản demo khởi tạo vai trò SUPER_ADMIN.
2. Từ tài khoản chọn **Quản trị SkyTrip** để xem số liệu Room và nhật ký gần đây. Dashboard tổng doanh thu tính từ đơn `CONFIRMED` đã lưu, theo tổng giá trong JSON vé; đây là số tiền demo.
3. **Quản lý tài khoản** tìm theo tên/email/điện thoại, lọc vai trò, khóa hoặc mở khóa. Chỉ SUPER_ADMIN thấy điều khiển đổi vai trò. ADMIN chỉ được khóa USER. Khóa và đổi role được ghi vào nhật ký.
4. **Danh mục bay** cho phép thêm/sửa sân bay, hãng, tuyến và tạo lịch bay. Tab Lịch bay có thao tác ngừng/kích hoạt; lịch hoạt động sẽ xuất hiện trong tìm kiếm sau khi khởi động danh mục Room.
5. **Đơn đặt vé** xem payload đã đặt, bao gồm khách, chuyến, tổng tiền; ADMIN/STAFF có thể hủy booking CONFIRMED khi chuyến còn đủ điều kiện và chưa check-in. Hủy đơn không giả lập refund. Các thanh toán là mô phỏng, chưa có transaction gateway.

Mã tuyến là ID số trong danh sách tab Tuyến. Lịch khởi hành/đến nhập `yyyy-MM-ddTHH:mm` (giờ địa phương). Do chưa có backend/hãng bay kết nối, lịch tự thêm là dữ liệu cục bộ để demo.

Hạn chế còn lại: chưa có giao diện lịch sử theo từng tài khoản, thanh toán không có bảng giao dịch riêng, chưa có CRUD ưu đãi/thông báo/support queue, chưa có biểu đồ hay bộ lọc thời gian. Màn hình lịch bay hiện tạo và đổi trạng thái (không có chỉnh sửa lịch bay hiện có). Không có push notification thật. Xem ma trận trong [ROLE_PERMISSION.md](ROLE_PERMISSION.md).
