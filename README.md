# SkyTrip

Ứng dụng Android đặt vé máy bay bằng Kotlin và XML Views. Dữ liệu chuyến bay được tạo từ lịch mẫu. Room lưu tài khoản, hành khách, đơn và hộp thư. DataStore lưu phiên đăng nhập và tùy chọn theo tài khoản. Navigation Component quản lý điều hướng, còn ViewModel và SavedStateHandle giữ lựa chọn trong quá trình đặt vé.

## Mở và chạy

1. Giải nén hoặc clone source, rồi mở thư mục gốc có `settings.gradle.kts` bằng **File → Open** trong Android Studio.
2. Chọn Gradle JDK 25 và cài Android SDK 37 theo cấu hình project. Project dùng Gradle Wrapper 9.6, AGP 9.4.1 và Kotlin tích hợp trong AGP. Nếu mở trên máy khác, chọn đường dẫn SDK của máy đó khi Android Studio hỏi.
3. Chạy cấu hình **app** trên emulator hoặc điện thoại Android 7.0 (API 24) trở lên.

Có thể build bằng PowerShell từ thư mục project.

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:connectedDebugAndroidTest
```

Các lệnh trên dùng JDK 25 qua cấu hình Gradle của máy. Trên máy này có thể đặt `JAVA_HOME` thành thư mục `jbr` đi kèm Android Studio. APK debug được tạo tại `app/build/outputs/apk/debug/app-debug.apk`.

## Tài khoản và luồng thử

- **Email** `demo@skytrip.vn`
- **Mật khẩu** `SkyTrip123`
- **Số điện thoại demo** `0905123456`
- **OTP mô phỏng** `123456`

Ở tab **Tài khoản**, chọn **Đăng nhập hoặc đăng ký**. Nút **Điền tài khoản demo** có sẵn trong màn hình đăng nhập bằng email. Tài khoản demo có ba hành khách mẫu và các đơn ở ba trạng thái. Có thể tạo tài khoản cục bộ khác để thử luồng đăng ký.

1. Từ **Trang chủ**, giữ mặc định Đà Nẵng → Hà Nội và chọn **Tìm chuyến bay**. Dùng **Bộ lọc** để đặt mức giá, hãng, khung giờ và điểm dừng. **So sánh giá** cho phép chuyển ngày.
2. Chọn chuyến và hạng vé. Khứ hồi tìm riêng chiều đi và chiều về. Nhiều chặng tìm riêng hai chặng do người dùng chọn. Chặng sau khởi hành ít nhất 60 phút sau khi chặng trước đến.
3. Xác nhận người liên hệ. Chọn từ danh bạ hoặc nhập hồ sơ cho từng hành khách. Chọn ghế và hành lý theo từng khách và từng chặng. Ghế trống được xếp tại bước xuất vé nếu chưa chọn.
4. Ở **Thanh toán**, thử mã `BAYTHU2024` cho hành trình nội địa. Kiểm tra tiền vé cơ bản, thuế phí, hành lý, ghế và ưu đãi. Chọn kết quả **Giao dịch thất bại** để thử lại, hoặc **Giao dịch thành công** để lưu đơn.
5. Xem vé điện tử, lưu bản văn bản hoặc chia sẻ qua Android Sharesheet. Vào **Đơn đặt chỗ → Chi tiết** để thử các dịch vụ của đơn.
6. Check-in diễn ra theo từng chặng, từ 24 giờ đến 60 phút trước giờ khởi hành. Việc đổi chuyến, nâng hành lý, hủy và hoàn vé thực hiện trước giờ bay tối thiểu 60 phút, khi chưa check-in. Hạng Tiết kiệm chỉ hỗ trợ hủy hoặc đổi. Điều kiện và số tiền mô phỏng hiển thị trước khi xác nhận.

## Thiết kế Figma

Đối chiếu 65 khung của **Page 1**, 8 điểm bắt đầu và 213 liên kết Prototype. Các đoạn xác nhận, hoàn tất và lựa chọn ngắn dùng hộp thoại Material hoặc màn hình chung có ViewBinding. Những trạng thái này nằm trong cùng luồng điều hướng bản gốc.

| Nhóm | Màn hình và bước triển khai |
| --- | --- |
| Tìm kiếm | Trang chủ, chọn sân bay, ngày, hành khách và hạng ghế, kết quả một chiều/khứ hồi/hai chặng, bộ lọc và so sánh giá |
| Đặt vé | Chi tiết chuyến, hạng vé, hồ sơ hành khách, sơ đồ ghế, hành lý ký gửi, mã ưu đãi, bảng giá, xác nhận thanh toán và vé điện tử |
| Chuyến đi | Ba tab trạng thái, chi tiết đơn, xác nhận hủy, đổi chuyến, hoàn vé, mua hành lý, check-in, thẻ lên máy bay và chia sẻ vé |
| Tài khoản | Đăng nhập email/OTP, đăng ký, khôi phục và đổi mật khẩu, chỉnh hồ sơ và ảnh đại diện, danh bạ, thêm/sửa/xóa hành khách và đăng xuất |
| Cài đặt | Tùy chọn hộp thư, ví thẻ mẫu, ngôn ngữ và tiền tệ theo Figma, điểm thưởng, điều khoản, hỗ trợ và đánh giá |
| Nội dung | Danh sách ưu đãi, chi tiết ưu đãi và lưu mã, hộp thư có trạng thái đã đọc, hạng hội viên và lịch sử SkyPoint |

Dùng lại 14 ảnh từ tệp `.fig`, gồm logo, ảnh đại diện, các điểm đến, khoang máy bay, ưu đãi và phòng chờ. Có 15 biểu tượng Figma được chuyển sang Android VectorDrawable, gồm thanh điều hướng, chuông và các trường tìm chuyến. Các biểu tượng riêng của từng hãng, một số biểu tượng phụ ở cài đặt và bộ biểu tượng đăng nhập đối tác chưa được đưa vào bản Android. Màn hình dùng Inter từ bảng chữ chính của thiết kế. QR và mã vạch minh họa trong Figma được thay bằng QR sinh từ đơn lưu trong Room.

## Phạm vi mô phỏng và phần bổ sung

- Lịch bay, giá, chỗ ngồi, ưu đãi, thanh toán, OTP, đặt lại mật khẩu, check-in, đổi chuyến, hoàn vé và hỗ trợ chạy cục bộ. Thông báo hiển thị trong hộp thư của ứng dụng. Hình thức đăng nhập đối tác và Wallet hệ thống nằm ngoài phạm vi bản demo.
- Mật khẩu được băm PBKDF2 với muối ngẫu nhiên. Thẻ mẫu chỉ có nhãn và bốn số minh họa. QR có ngữ cảnh demo và không dùng tại sân bay.
- Bổ sung tìm kiếm riêng từng chặng, khoảng đệm nối chuyến, kiểm tra tuổi theo loại hành khách, giữ ghế trong giao dịch Room và khóa giao dịch theo mã lần đặt. Những phần này giúp kiểm thử đặt khứ hồi và tránh hai đơn cùng giữ một ghế.
- Bổ sung bảng giá thay đổi trực tiếp, trạng thái rỗng và lỗi theo trường, thanh toán thất bại thử lại, xuất vé văn bản và thông báo sau thao tác. Mã đặt chỗ, vé và thẻ lên máy bay đọc từ cùng một đơn đã lưu.

## Kiểm thử

- Lần build bàn giao: 6 kiểm thử unit passed; Pixel 6 Android 13 chạy 7 kiểm thử instrumentation passed, gồm migration v1→v3, rollback orphan, permission/database, booking Room.
- APK cài và mở được trên Pixel 6; MainActivity là Activity đang resumed và không có crash AndroidRuntime tại thời điểm smoke test.
- Các ca UI đặt vé và Sharesheet được kiểm thử ở vòng làm việc trước khi mở rộng Admin; chưa lặp lại toàn bộ thao tác UI sau thay đổi Admin.

## Phân quyền và quản trị

- Tài khoản demo `demo@skytrip.vn` / `SkyTrip123` là **SUPER_ADMIN**. Tài khoản đăng ký mới luôn là **USER**; không có trường đổi role trong form đăng ký.
- Ma trận tập trung hỗ trợ **SUPER_ADMIN**, **ADMIN**, **STAFF**, **USER**. Repository kiểm tra quyền và trạng thái tài khoản từ Room cho mọi thao tác quản trị; menu/điều hướng chỉ là lớp giao diện bổ sung.
- Dashboard có thống kê tài khoản, role, đơn, chuyến bay và doanh thu tính từ booking đã xác nhận, cùng nhật ký gần đây. Admin quản lý role/khóa tài khoản theo chính sách; quản trị danh mục sân bay, hãng, tuyến và lịch bay; lịch bay đang hoạt động có thể xuất hiện trong tìm kiếm.
- Room migration `1 → 2 → 3` giữ tài khoản, hành khách, booking và thông báo; thêm role, trạng thái, danh mục bay và audit log. Không dùng destructive migration. V1 orphan rows làm migration dừng an toàn.
- Đây là phân quyền phía ứng dụng trên SQLite cục bộ, **không phải bảo mật cấp máy chủ**. Tài liệu chi tiết: [Hướng dẫn Admin](docs/ADMIN_GUIDE.md), [ma trận quyền](docs/ROLE_PERMISSION.md), [cơ sở dữ liệu](docs/DATABASE.md), [SQL schema](docs/database/schema.sql), [ERD](docs/ERD.md), [kiểm thử](docs/TESTING.md). Schema Room export nằm tại [3.json](app/schemas/com.ute.skytrip.data.SkyDatabase/3.json).

## Phạm vi Admin còn thiếu

Không có backend, cổng thanh toán hoặc kết nối hãng bay. Thanh toán và OTP vẫn mô phỏng. Chưa có bảng giao dịch thanh toán riêng, biểu đồ/bộ lọc báo cáo theo thời gian, lịch sử theo từng tài khoản, hay CRUD quản trị ưu đãi/thông báo/hàng đợi hỗ trợ. Xem [ADMIN_GUIDE.md](docs/ADMIN_GUIDE.md) để biết cách thử và giới hạn của từng phần.

## Thông tin cài đặt bổ sung

- Android Studio dùng Gradle JDK 25 theo cấu hình môi trường dự án; cài Android SDK Platform 37. Wrapper là Gradle 9.6, AGP 9.4.1, `minSdk` 24. Thiết bị/emulator cần Android 7.0 (API 24) trở lên.
- Các thư viện chính gồm Material Components, Navigation, ViewModel/Lifecycle, RecyclerView, Room 2.8.4 và Preferences DataStore. Mở source trên máy khác không cần đường dẫn SDK cá nhân; cấu hình SDK local trong Android Studio.
- Build APK debug: `app/build/outputs/apk/debug/app-debug.apk`.
- Mật khẩu được băm PBKDF2. OTP, khôi phục mật khẩu, thanh toán và dịch vụ hãng bay vẫn là mô phỏng ngoại tuyến; không thu tiền thật hay lưu CVV/số thẻ đầy đủ.
