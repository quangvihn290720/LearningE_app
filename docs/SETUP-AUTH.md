# Cài đặt đăng nhập Google, xác thực email và Cloudflare Turnstile (app)

Hướng dẫn phía app. Phía máy chủ (biến môi trường, Resend, bản ghi DNS) nằm ở
[LearningE_Server/docs/SETUP-AUTH.md](https://github.com/quangvihn290720/LearningE_Server/blob/main/docs/SETUP-AUTH.md).
Làm phía máy chủ trước: app mới gặp máy chủ cũ sẽ coi mọi tài khoản là chưa xác thực email.

Khóa đặt trong `local.properties` (hoặc `~/.gradle/gradle.properties`), **không commit**. Không dán khóa vào chat hay
issue.

| Khóa | Mặc định | Dùng cho | Trống thì |
|---|---|---|---|
| `learninge.googleWebClientId` | (trống) | Web client ID OAuth, **cùng giá trị** với `GOOGLE_CLIENT_IDS` của máy chủ | Không hiện nút *Đăng nhập với Google* |
| `learninge.turnstileSiteKey` | (trống) | Site key của widget Turnstile | Không hiện ô Turnstile ở màn Đăng ký |
| `learninge.turnstileHost` | (trống) | Tên miền trần có trong Hostname của widget, ví dụ `ten-mien.com` (không `https://`, không `/`) | Không hiện ô Turnstile |

Xác thực email không cần khóa nào ở app. Secret của Turnstile và khóa Resend chỉ nằm ở máy chủ.

## 1. Chạy thử không cần khóa thật

```properties
# local.properties
learninge.turnstileSiteKey=1x00000000000000000000AA
learninge.turnstileHost=localhost
```

- Site key `1x00000000000000000000AA` là khóa thử của Cloudflare, luôn qua. Ghép với secret thử
  `1x0000000000000000000000000000000AA` ở máy chủ.
- Máy chủ `APP_ENV=dev` không có `RESEND_API_KEY` thì mã xác thực in ra log auth
  (`docker compose -f deploy/docker-compose.yml logs auth | grep "mail dev"`). Đặt `REQUIRE_VERIFIED_EMAIL=false` ở máy
  chủ để bỏ hẳn bước xác thực.
- Nút Google cần Web client ID thật (mục 2). Emulator phải là bản có **Google Play** và đã đăng nhập một tài khoản Google.

## 2. Đăng nhập Google

1. Trên Google Cloud tạo client **Web application** (xem hướng dẫn máy chủ mục 2.1). Chép Client ID vào
   `learninge.googleWebClientId`.
2. Lấy SHA-1 của khóa ký:

   ```bash
   ./gradlew :app:signingReport
   ```

   Lấy dòng `SHA1` của biến thể `debug` (khóa `debug.keystore` hoặc khóa debug mặc định của máy) và `release`
   (`learninge-release.jks`).
3. Tạo client **Android** cho từng SHA-1, package `com.learninge.app`. Không cần chép Client ID của client Android vào
   đâu cả, Google chỉ cần nó tồn tại.
4. Khi OAuth consent screen còn ở *Testing*, thêm email Google của người thử vào Test users.
5. Build lại app (Sync Gradle để `BuildConfig.GOOGLE_WEB_CLIENT_ID` đổi).

Luồng trong app: nút ở màn Đăng nhập và Đăng ký gọi Credential Manager (`GetSignInWithGoogleOption`), lấy ID token
rồi gọi `SignInWithGoogle`. Đăng nhập đi chung đường với đăng nhập thường, vẫn hỏi trước nếu đổi tài khoản làm mất
thay đổi chưa đồng bộ. Tài khoản tạo bằng Google không có mật khẩu: tab Tôi ẩn *Đổi mật khẩu*, *Xóa tài khoản* hỏi
chọn lại tài khoản Google thay vì mật khẩu.

## 3. Xác thực email

- Đăng ký xong app mở màn **Xác thực email** (`VerifyEmailFragment`): email của tài khoản, ô nhập 6 chữ số (gõ kèm
  khoảng trắng hay gạch nối vẫn được), *Xác nhận*, *Gửi lại mã* có đếm ngược 60 giây, *Đăng xuất*.
- Mở app khi tài khoản chưa xác thực thì vào thẳng màn này. Đồng bộ tự động tạm dừng.
- Máy chủ trả `EMAIL_NOT_VERIFIED` cho Sync hay Leaderboard thì app không đăng xuất mà đưa người dùng về màn này.
- Chế độ Khách không bị ảnh hưởng. Tài khoản đăng ký trước khi nâng cấp máy chủ được coi là đã xác thực.

## 4. Turnstile ở màn Đăng ký

1. Trên Cloudflare tạo widget Turnstile (hướng dẫn máy chủ mục 4), Hostname là tên miền của bạn.
2. Điền site key và tên miền vào `local.properties`, build lại.

`TurnstileView` tạo một WebView riêng, nạp trang bằng `loadDataWithBaseURL("https://" + TURNSTILE_HOST + "/", ...)`
để gốc trang trùng Hostname của widget. Chỉ WebView này bật JavaScript, chỉ cho tải `challenges.cloudflare.com`. Nút
Đăng ký chỉ bấm được khi đã có token. Token dùng một lần: đăng ký không thành công thì ô tự lấy token mới.

## 5. Sự cố thường gặp

| Hiện tượng | Cách xử lý |
|---|---|
| Không thấy nút Google | `learninge.googleWebClientId` trống hoặc chưa Sync Gradle |
| Bấm Google báo không có tài khoản | Emulator không có Google Play hoặc chưa đăng nhập Google, thiếu client Android đúng SHA-1 của khóa đang ký |
| Bấm Google báo lỗi cấu hình (`DEVELOPER_ERROR`, mã 10) | SHA-1 hoặc package của client Android không khớp, kiểm lại bằng `signingReport` |
| "Không xác minh được tài khoản Google" | Web client ID của app khác `GOOGLE_CLIENT_IDS` của máy chủ |
| "Máy chủ chưa bật đăng nhập Google" | Máy chủ chưa có `GOOGLE_CLIENT_IDS` |
| Không nhận được mã | Xem thư mục Spam, chờ 60 giây rồi *Gửi lại mã*, ở dev xem log auth |
| "Mã xác thực đã hết hạn" | Mã quá 15 phút hoặc đã sai 5 lần, bấm *Gửi lại mã* |
| Không thấy ô Turnstile | Site key hoặc tên miền trống, hoặc tên miền ghi kèm `https://` hay `/` |
| Ô Turnstile báo lỗi tên miền | `learninge.turnstileHost` không có trong Hostname của widget |
| "Không xác minh được bạn là người thật" | Site key và secret không cùng một widget, hoặc token đã quá 300 giây, bấm *Thử lại* |

## 6. Mã nguồn liên quan

| Phần | Lớp |
|---|---|
| Gọi máy chủ | `data/remote/AuthRemote` (`signInWithGoogle`, `sendVerificationEmail`, `verifyEmail`, `deleteAccount(password, googleIdToken)`), `Rpc`, `GrpcErrorMapper` |
| Nghiệp vụ | `domain/AuthService`, `domain/rules/VerificationCodeRules`, `domain/rules/ResendCountdown` |
| Trạng thái tài khoản | `core/SessionStore` (cờ email đã xác thực, có mật khẩu, đã liên kết Google, giữ trong SharedPreferences, không đổi CSDL), `core/SessionEvents.unverified()` |
| Giao diện | `ui/common/GoogleSignIn`, `ui/auth/VerifyEmailFragment`, `VerifyEmailViewModel`, `VerifyEmailState`, `TurnstileView`, `TurnstileRules` |
| Test JVM | `VerificationCodeRulesTest`, `ResendCountdownTest`, `VerifyEmailStateTest`, `TurnstileRulesTest`, `GrpcErrorMapperTest` |
