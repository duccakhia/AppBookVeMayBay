# Kiểm thử SkyTrip

## Lệnh

```powershell
./gradlew.bat :app:assembleDebug
./gradlew.bat :app:testDebugUnitTest
./gradlew.bat :app:connectedDebugAndroidTest
```

## Ca kiểm thử

- Unit: lịch tìm kiếm, lọc/sắp xếp và cách tính giá.
- Room migration v1→v2→v3: tài khoản, khách, đơn, thông báo giữ nguyên; thêm danh mục; FK/index hiện diện; migration từ chối hàng mồ côi và giữ DB nguồn.
- Permission: tài khoản USER bị chặn quản trị, role self-change bị từ chối; SUPER_ADMIN quản lý role; hành vi khóa tài khoản.
- Booking hiện có: đặt vé, chống đơn trùng, đọc lại sau khi mở DB, hủy đơn và dịch vụ vé.

Ghi lại kết quả thực tế mỗi lần chạy trong bàn giao. Test trên thiết bị/emulator cần ADB đang kết nối; nếu không có thiết bị, báo phần connected test là chưa chạy.

## Kết quả lần kiểm thử bàn giao

- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:testDebugUnitTest`: thành công; unit 6/6.
- `:app:connectedDebugAndroidTest`: Pixel_6 API 33, 7/7 thành công (bao gồm migration v1→v3, rollback orphan, role checks và luồng Room).
- Cài APK lên Pixel_6, mở launcher bằng `monkey`: MainActivity ở trạng thái resumed, AndroidRuntime không ghi crash.
