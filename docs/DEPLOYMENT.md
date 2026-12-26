# Cài đặt, cấu hình và phát hành

## 1. Môi trường phát triển

| Cần | Ghi chú |
|---|---|
| Android Studio bản mới (hỗ trợ AGP 9.1) | Gradle JDK = `jbr` đi kèm Android Studio (Settings → Build Tools → Gradle) |
| Android SDK Platform 36 | Gradle tự tải sau khi chấp nhận license (`sdkmanager --licenses`) |
| Emulator hoặc máy thật Android 10 (API 29) trở lên | |
| `JAVA_HOME` | Chỉ cần khi chạy `gradlew` ở terminal: trỏ về `<thư mục Android Studio>/jbr` (JDK 17+) |

```bash
git clone https://github.com/at1308033-sketch/LearningE_app.git
```

Mở thư mục trong Android Studio → *Trust Project* → chờ Sync → Run `app`. Android Studio tự tạo `local.properties` (chứa `sdk.dir`, không commit). Trên Windows dùng `gradlew.bat` (PowerShell: `.\gradlew`).

```bash
./gradlew installDebug                  # cài bản debug lên emulator đang chạy
./gradlew lint testDebugUnitTest        # kiểm tra giống CI
```

## 2. Kết nối server

App chạy được không cần server (chế độ khách). Muốn đăng nhập/đồng bộ thì chạy [LearningE_Server](https://github.com/quangvihn290720/LearningE_Server) theo README của repo đó.

Cấu hình đặt trong `local.properties` (hoặc `~/.gradle/gradle.properties`), **không commit**:

| Khóa | Mặc định | Dùng cho |
|---|---|---|
| `learninge.grpcHost` | `10.0.2.2` | Bản debug: địa chỉ server (`10.0.2.2` = máy tính khi chạy trên emulator) |
| `learninge.grpcPort` | `50051` | Bản debug: cổng |
| `learninge.grpcTls` | `false` | Bản debug: bật TLS nếu server có chứng chỉ |
| `learninge.grpcLanHosts` | (trống) | Bản debug trên máy thật: IP LAN của máy chạy server, cách nhau bởi dấu phẩy. Chỉ host trong danh sách này (và emulator) mới được kết nối không mã hóa |
| `learninge.releaseGrpcHost` | `api.vinhlinh-story.live` (trong `gradle.properties`) | Bản release: tên miền server — release luôn dùng TLS, build dừng nếu trống |
| `learninge.releaseGrpcPort` | `443` | Bản release: cổng |
| `learninge.googleWebClientId` | (trống) | Web client ID OAuth của Google, trùng `GOOGLE_CLIENT_IDS` của server. Trống thì ẩn nút Đăng nhập với Google |
| `learninge.turnstileSiteKey`, `learninge.turnstileHost` | (trống) | Site key và tên miền của widget Cloudflare Turnstile ở màn Đăng ký. Trống thì không hiện ô Turnstile |

Cách lấy các khóa này từng bước: [SETUP-AUTH.md](SETUP-AUTH.md).

Bản debug hiện địa chỉ server đang dùng ở màn Trạng thái đồng bộ (tab Tôi).

## 3. Build APK release

1. **Tạo keystore (một lần, nhóm trưởng giữ):**
   ```bash
   keytool -genkeypair -v -keystore learninge-release.jks -alias learninge -keyalg RSA -keysize 2048 -validity 10000
   ```
   Lưu file ngoài repo và sao lưu; mất keystore thì không cài đè được bản đã phát hành.
2. **Khai báo trong `local.properties`:**
   ```properties
   learninge.releaseStoreFile=../learninge-release.jks
   learninge.releaseStorePassword=********
   learninge.releaseKeyAlias=learninge
   learninge.releaseKeyPassword=********
   ```
3. **Tăng phiên bản** `versionCode` (+1 mỗi lần phát hành) và `versionName` trong `app/build.gradle.kts`.
4. **Build, kiểm tra, cài thử:**
   ```bash
   ./gradlew clean lint testDebugUnitTest assembleRelease
   ```
   ```bash
   apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```
   ```bash
   adb install -r app/build/outputs/apk/release/app-release.apk
   ```
5. **Gắn tag** và đổi tên APK thành `LearningE-vX.Y.Z.apk` khi nộp:
   ```bash
   git tag -a v1.0.0 -m "Bản nộp đồ án" && git push origin v1.0.0
   ```

Bản release bật R8 (rút gọn mã và tài nguyên). Dữ liệu mẫu trong `app/src/debug/` không có trong bản release.

## 4. Cập nhật nội dung học và proto

Seed (`app/src/main/assets/seed/`) và proto (`app/src/main/proto/`) là bản chép từ LearningE_Server — **sửa ở server rồi chép lại**, không sửa tay:

```powershell
tools/sync-content.ps1 -Server D:\path\to\LearningE_Server   # cập nhật seed + app/seed.lock
```
```powershell
tools/sync-proto.ps1 -Server D:\path\to\LearningE_Server     # cập nhật proto + proto.lock
```

Đổi lược đồ CSDL thì tăng `DATABASE_VERSION` trong `DatabaseHelper` và viết bước `onUpgrade`.

## 5. Sự cố thường gặp

| Triệu chứng | Cách xử lý |
|---|---|
| `JAVA_HOME is set to an invalid directory` | Trỏ `JAVA_HOME` về `<Android Studio>/jbr`, mở terminal mới; hoặc build trong Android Studio |
| `SDK location not found` | Mở dự án bằng Android Studio để tự tạo `local.properties`, hoặc tự ghi `sdk.dir=…` |
| Sync báo Android Gradle Plugin không được hỗ trợ | Cập nhật Android Studio; đừng hạ phiên bản AGP trong `gradle/libs.versions.toml` |
| `proto khác proto.lock` | Ai đó sửa tay file `.proto`: hoàn tác, chạy `tools/sync-proto.ps1` |
| `Bản release cần learninge.releaseGrpcHost` | Thêm khóa đó vào `local.properties` (mục 2) |
| Không thấy nút Google, ô Turnstile, hoặc đăng nhập Google lỗi | Xem [SETUP-AUTH.md](SETUP-AUTH.md) mục 5 |
| Đăng nhập báo mất mạng / không kết nối được server | Server chưa chạy, sai host/port; trên máy thật bản debug phải khai `learninge.grpcLanHosts` |
| Crash sau khi đổi lược đồ CSDL | Quên tăng `DATABASE_VERSION` / thiếu `onUpgrade`; khi phát triển có thể gỡ app để tạo CSDL mới |
| Bấm loa không đọc | Máy thiếu giọng đọc: Cài đặt → Ngôn ngữ → Chuyển văn bản thành giọng nói → tải giọng tiếng Anh |
| Nhắc học không hiện | Cấp quyền thông báo; tắt tối ưu pin cho LearningE (Xiaomi/Oppo/Samsung); kiểm tra bằng `adb shell dumpsys alarm` |
| Import CSV lỗi dấu / sai định dạng | Lưu file dạng *CSV UTF-8*, dấu phẩy, tối đa 1 MB / 2000 dòng |
| Lấy CSDL ra xem | `adb exec-out run-as com.learninge.app cat databases/learninge.db > learninge.db` rồi mở bằng DB Browser for SQLite |
