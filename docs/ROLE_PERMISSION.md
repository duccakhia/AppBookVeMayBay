# Vai trò và quyền SkyTrip

Room v3 giữ vai trò `SUPER_ADMIN`, `ADMIN`, `STAFF`, `USER`; `PermissionChecker` là ma trận quyền tập trung. Fragment chỉ điều khiển hiển thị/điều hướng, còn `SkyRepository` xác thực phiên DataStore, đọc role/active từ Room và kiểm tra trước khi đọc hoặc ghi dữ liệu quản trị.

| Quyền | SUPER_ADMIN | ADMIN | STAFF | USER |
|---|---:|---:|---:|---:|
| Dashboard | ✓ | ✓ | ✓ | — |
| Quản lý tài khoản | ✓ | ✓ (user) | — | — |
| Quản lý role đặc quyền | ✓ | — | — | — |
| Xem/quản lý nghiệp vụ đơn | ✓ | ✓ | ✓ (xem/trạng thái được cấp) | đơn của mình |
| Danh mục bay | ✓ | ✓ | — | tìm kiếm |
| Báo cáo, nhật ký, thanh toán mô phỏng | ✓ | ✓ (chỉ đọc nhật ký) | — | — |
| Hỗ trợ | ✓ | ✓ | ✓ | gửi yêu cầu |

Đăng ký luôn tạo `USER`. Chỉ SUPER_ADMIN có thể thay đổi role, không tự đổi quyền của phiên đang hoạt động; Admin không thể đặt SUPER_ADMIN hoặc sửa role của tài khoản đặc quyền. Không thể khóa chính mình hoặc khóa SUPER_ADMIN; không thể hạ SUPER_ADMIN cuối cùng. Tài khoản khóa không đăng nhập được và repository từ chối phiên không hoạt động.

Đây là kiểm soát tại ứng dụng trên SQLite thiết bị. Nó không phải kiểm soát máy chủ; ai có thể sửa APK hoặc DB thiết bị vẫn có thể vượt qua. Môi trường thực tế cần API backend xác thực quyền.
