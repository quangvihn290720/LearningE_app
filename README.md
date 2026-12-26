# LearningE — ứng dụng học tiếng Anh trên Android

Đồ án môn **Lập trình di động (MOPR331279)**, HK1 2026–2027 — Trường Đại học Công nghệ Kỹ thuật TP.HCM.

LearningE giúp người mới học tiếng Anh học đều mỗi ngày: đăng nhập bằng email hoặc Google (có xác thực email và chống bot bằng Cloudflare Turnstile khi đăng ký), học từ theo chủ đề bằng flashcard, ôn tập theo hộp Leitner, làm quiz, tự tạo bộ từ (import/export CSV), luyện thi TOEIC/IELTS/Aptis có tính giờ, theo dõi chuỗi ngày học, nhắc học hằng ngày và bảng xếp hạng tuần.

App chạy **offline-first**: mọi dữ liệu nằm trong SQLite trên máy, dùng được cả khi không mạng hoặc ở chế độ khách. Khi đăng nhập, app đồng bộ với máy chủ [LearningE_Server](https://github.com/quangvihn290720/LearningE_Server) qua gRPC.

## Thành viên
- Phan Anh Tuấn (nhóm trưởng)
- Nguyễn Đức Quang Vinh
- Nguyễn Tấn Thành
- Lê Văn Tấn Lực

## Công nghệ
Java 17 · Android SDK 36 (min 29 — Android 10) · Material 3, ViewBinding, Navigation + Safe Args · SQLite (`SQLiteOpenHelper`, không ORM) · gRPC (`grpc-okhttp` + protobuf-lite) · JUnit, Espresso · Gradle 9.3 / AGP 9.1 · CI GitHub Actions.

## Chạy nhanh
Mở thư mục trong Android Studio (Gradle JDK = JBR đi kèm), chờ Sync rồi Run `app` trên emulator Android 10+. Hoặc dòng lệnh:

```bash
./gradlew assembleDebug                 # APK: app/build/outputs/apk/debug/
./gradlew lint testDebugUnitTest        # giống CI
./gradlew connectedDebugAndroidTest     # test trên emulator (DAO, Service, đồng bộ)
```

Không có server vẫn dùng được app ở chế độ khách. Cấu hình server, ký bản release, xử lý sự cố: [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md). Bật đăng nhập Google và Turnstile: [docs/SETUP-AUTH.md](docs/SETUP-AUTH.md).

## Cấu trúc thư mục
```
app/src/main/java/com/learninge/app/   mã nguồn — giải thích ở docs/ARCHITECTURE.md
app/src/main/res/                      layout, drawable, navigation, strings
app/src/main/assets/seed/              nội dung học có sẵn (JSON) — bản chép từ server, không sửa tay
app/src/debug/assets/seed/             dữ liệu mẫu chỉ có ở bản debug
app/src/main/proto/                    hợp đồng gRPC — bản chép từ server, không sửa tay
app/src/test/                          unit test JVM (chủ yếu domain/rules)
app/src/androidTest/                   test trên thiết bị (SQLite thật)
tools/                                 script đồng bộ seed và proto từ LearningE_Server
docs/                                  ARCHITECTURE, DEPLOYMENT, SETUP-AUTH, design/ (SVG gốc của icon/minh họa, giấy phép font), diagrams/ (sơ đồ UML dạng draw.io + PNG)
```

## Tài liệu
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — app được tổ chức thế nào, tính năng nằm ở lớp nào, dữ liệu và đồng bộ chạy ra sao.
- [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) — cài môi trường, cấu hình server, build và ký APK release, sự cố thường gặp.
- [docs/SETUP-AUTH.md](docs/SETUP-AUTH.md) — cài đặt đăng nhập Google, xác thực email, Cloudflare Turnstile; chạy thử không cần khóa thật; sự cố thường gặp.
- [docs/diagrams/README.md](docs/diagrams/README.md) — sơ đồ UML (draw.io + PNG) dùng cho báo cáo.
- Thiết kế giao diện: [Figma v2](https://www.figma.com/design/exLWP8ZETekA11XOaD3K25/V2_App_English_Learning).

## Quy ước làm việc
- Không push thẳng `main`: tạo nhánh, mở PR, CI xanh mới merge.
- Chuỗi giao diện để trong `strings.xml`; màu/kích thước dùng `@color/…`, `@dimen/…`.
- SQL chỉ dùng tham số `?`; không truy vấn CSDL trên luồng giao diện (dùng `AppExecutors`).
- Không commit `local.properties`, keystore, mật khẩu, `*.db`.
- Mỗi người phải tự giải thích và sửa được phần code mình làm.
