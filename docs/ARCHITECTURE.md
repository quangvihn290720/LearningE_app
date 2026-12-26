# Kiến trúc LearningE

Tài liệu này giải thích app được tổ chức thế nào, để một người mới (hoặc người chấm) đọc 10 phút là biết tìm code ở đâu.

## 1. Bức tranh chung

```mermaid
flowchart LR
  UI["ui/*<br/>Fragment + ViewModel"] --> DOM["domain/*<br/>Service"]
  DOM --> RULES["domain/rules<br/>Java thuần, có unit test"]
  DOM --> REPO["data/repo, data/dao"]
  REPO --> DB[("SQLite<br/>learninge.db")]
  SEED["assets/seed/*.json"] -->|SeedLoader| DB
  DOM --> REMOTE["data/remote<br/>gRPC client"]
  SYNC["sync/<br/>SyncManager"] --> REPO
  SYNC --> REMOTE
  REMOTE -->|gRPC, TLS ở bản release| SERVER["LearningE_Server<br/>(repo riêng)"]
```

- **MVVM 3 tầng:** giao diện (`ui`) → nghiệp vụ (`domain`) → dữ liệu (`data`). Fragment không gọi DAO trực tiếp.
- **Offline-first:** mọi màn hình đọc/ghi SQLite trên máy. Server chỉ dùng cho tài khoản, đồng bộ, bảng xếp hạng và tải nội dung mới; mất mạng thì app vẫn chạy bình thường.
- **Chế độ khách:** bấm "Trải nghiệm ngay không cần tài khoản" ở màn đăng nhập để học không cần tài khoản (`AuthService.enterGuestMode`); khách không đồng bộ, không nhắc học.
- **Không dùng thư viện DI hay ORM:** `core/ServiceLocator` tạo mọi đối tượng một lần khi app khởi động; SQL viết tay trong DAO.

## 2. Các gói mã nguồn (`com.learninge.app`)

| Gói | Chứa gì |
|---|---|
| `LearningEApp` | Lớp `Application`, tạo `ServiceLocator` |
| `core` | `ServiceLocator`, `AppExecutors` (luồng `main`, `dbRead`, `dbWrite`, `io`), `Result`/`ErrorCode`, `SessionStore` (người dùng hiện tại, khách hay đã đăng nhập) |
| `ui/<tính năng>` | Activity/Fragment + ViewModel + Adapter. `AuthActivity` (đăng nhập) và `MainActivity` (5 tab: Trang chủ, Học, Luyện tập, Tra từ, Tôi) |
| `domain` | Các Service — nơi chứa nghiệp vụ, gom nhiều DAO trong một giao dịch |
| `domain/rules` | Quy tắc thuần Java, **không import `android.*`**, đều có unit test: `LeitnerScheduler`, `StreakCalculator`, `QuizGenerator`, `AnswerChecker`, `CsvCodec`, `XpRules`, `ExamRules`, `TextNormalizer`… |
| `data/db` | `DatabaseHelper` (phiên bản CSDL), `DbSchema` (câu `CREATE TABLE`), `SeedLoader`, `ContentWriter`, `Tx` (giao dịch) |
| `data/dao` | Mỗi bảng/nhóm bảng một DAO, chỉ SQL có tham số `?` |
| `data/repo` | Repository ghép nhiều DAO; `SyncOutbox`/`SyncInbox` cho đồng bộ |
| `data/remote` | gRPC: `GrpcClient` (một kênh dùng chung), `AuthRemote`, `SyncRemote`, `ContentRemote`, `LeaderboardRemote`, `RetryPolicy`, `GrpcErrorMapper`, `TokenStore`, `NetworkMonitor` |
| `data/io` | Đọc file seed JSON, đọc/ghi file qua Storage Access Framework |
| `sync` | `SyncManager` (một lượt đẩy + kéo), `SyncScheduler` (khi nào chạy) |
| `reminder` | `ReminderScheduler` (AlarmManager), `ReminderReceiver`, `BootReceiver` (đặt lại báo thức sau khi khởi động máy) |

Một thao tác điển hình, ví dụ chấm một thẻ flashcard: `FlashcardViewModel.rate` → `StudyService.rate` (chạy trên `dbWrite`) → `StudyRepository.rate` → `LeitnerScheduler.nextBox` tính hộp mới, `CardProgressDao` ghi hộp mới và đánh dấu `dirty = 1` để lần đồng bộ sau đẩy lên server → ViewModel cập nhật `LiveData` → Fragment vẽ lại. Mỗi lần chấm "Chưa nhớ" cộng 1 vào `lapse_count` của thẻ. Khi mở phiên ôn, `StudyService` lấy tối đa 500 thẻ đến hạn rồi `ReviewPriority` chọn 50 thẻ có điểm cao nhất: 3 × số lần quên + số ngày quá hạn + 2 × (5 − hộp). Chỉ khi kết thúc phiên, `StudyService.finishSession` mới ghi `study_log`, chuỗi ngày và XP.

## 3. Tính năng nằm ở đâu

| Tính năng | Giao diện (`ui/…`) | Nghiệp vụ chính |
|---|---|---|
| Đăng ký, đăng nhập, quên mật khẩu, thiết lập lần đầu, khách | `auth` | `AuthService`, `AccountRules` |
| Đăng nhập với Google, xác thực email bằng mã 6 số, chống bot Turnstile ở Đăng ký ([SETUP-AUTH.md](SETUP-AUTH.md)) | `common/GoogleSignIn`, `auth/VerifyEmailFragment`, `auth/TurnstileView` | `AuthService`, `VerificationCodeRules`, `ResendCountdown`, `TurnstileRules` |
| Chủ đề, danh sách từ, chi tiết từ, phát âm (thường và chậm 0.6x), yêu thích | `learn`, `common/TtsHelper`, `common/Speaker` | `DeckService`, `FavoriteDao` |
| Luyện phát âm: nói vào micro, chấm điểm 0–100 | `common/PronunciationPractice` (trình nhận dạng giọng nói của máy) | `PronunciationScorer` (Levenshtein) |
| Học từ mới và ôn tập (Leitner 5 hộp, giãn cách 1-2-4-7-14 ngày, tối đa 50 thẻ/phiên; thẻ hay quên ôn trước) | `study` | `StudyService`, `LeitnerScheduler`, `ReviewPriority` |
| Quiz 5 dạng câu (Anh→Việt, Việt→Anh, nghe chọn, điền từ, sắp xếp câu), lịch sử | `practice` | `QuizGenerator`, `AnswerChecker` |
| Bộ từ tự tạo, thêm/sửa/xóa từ, import/export CSV | `deck` | `DeckEditor`, `ImportExportService`, `CsvCodec` |
| Luyện thi TOEIC/IELTS/Aptis: làm bài có giờ, kết quả, lịch sử, tài nguyên | `exam` | `ExamService`, `ExamRules` |
| Tra từ (bỏ dấu, lọc, yêu thích) | `search` | `SearchCoordinator`, `TextNormalizer` |
| Trang chủ, tiến độ, chuỗi ngày, biểu đồ 7 ngày | `home`, `me` | `ProgressService`, `StatisticsService`, `StreakCalculator` |
| XP và bảng xếp hạng tuần (có bản lưu khi offline) | `leaderboard` | `XpService`, `LeaderboardService` |
| Đồng bộ, thiết bị đăng nhập, đổi mật khẩu | `me` | `SyncManager`, `AuthService` |
| Nhắc học hằng ngày | `me` (cài đặt) | `reminder/*`, `ReminderRules` |

## 4. Dữ liệu

CSDL `learninge.db` (phiên bản hiện tại trong `DatabaseHelper.DATABASE_VERSION`). Các bảng chính:

| Nhóm | Bảng |
|---|---|
| Người dùng | `users`, `user_settings` |
| Nội dung | `languages`, `decks`, `words`, `exam_tests`, `exam_questions`, `content_version`, `seed_meta` |
| Tiến độ học | `card_progress`, `favorites`, `study_log`, `quiz_attempts`, `quiz_answers`, `exam_attempts`, `exam_answers`, `xp_events` |
| Đồng bộ / cache | `sync_state`, `leaderboard_cache` |

Đổi lược đồ: tăng `DATABASE_VERSION` và viết bước nâng cấp trong `onUpgrade` — không xóa dữ liệu người dùng.

**Nội dung có sẵn (seed):** `app/src/main/assets/seed/` gồm `languages.json`, `exams.json` và `decks/*.json` (T01–T15 chủ đề, X01–X03 bộ luyện thi, J01–J02 tiếng Nhật). Đây là **bản chép** từ thư mục `content-data/` của LearningE_Server bằng `tools/sync-content.ps1`; mã băm ghi trong `app/seed.lock`. `SeedLoader` nạp vào CSDL khi mở app, chạy lại bao nhiêu lần cũng được (chỉ ghi mục có `version` mới hơn, sửa từ tại chỗ theo `uid` nên không mất tiến độ). Sau đó `ContentService` hỏi server có bộ/đề mới không.

## 5. Đồng bộ với server

- Hợp đồng gRPC nằm ở `app/src/main/proto/learninge/app/v1/` (`auth`, `sync`, `content`, `leaderboard`, `common`). Đây cũng là **bản chép** từ server (`tools/sync-proto.ps1`); build sẽ dừng nếu file `.proto` khác `proto.lock`.
- Bản ghi người dùng sửa trên máy được đánh dấu `dirty = 1`. `SyncManager` **đẩy** các bản ghi bẩn theo lô ≤ 500, rồi **kéo** thay đổi từ server theo trang. Riêng lần đồng bộ đầu tiên trên một máy (con trỏ kéo `cursor = 0`) thì **kéo trước** để biết server đã có gì, sau đó mới đẩy. Loại bản ghi đồng bộ: cài đặt, bộ từ, từ, tiến độ thẻ, yêu thích, ngày học, lượt quiz, lượt thi, XP (`SyncType`).
- `SyncScheduler` chạy đồng bộ ngay sau khi đăng nhập, khi mở app (tối đa 5 phút một lần), khi có mạng trở lại, sau mỗi phiên học/quiz/thi, và khi bấm "Đồng bộ ngay" ở tab Tôi. Không chạy nền khi app đã tắt.
- Lỗi mạng được thử lại theo `RetryPolicy`; lỗi server được đổi thành `ErrorCode` để hiện thông báo dễ hiểu (`GrpcErrorMapper`).

## 6. Bảo mật

- Mật khẩu chỉ gửi lên server qua gRPC và được băm ở server; app chỉ giữ **token phiên**, mã hóa AES-GCM bằng khóa Android Keystore (`TokenStore`).
- Đăng nhập Google chỉ gửi ID token lên server, server tự kiểm chữ ký với khóa của Google. Tài khoản chưa xác thực email bị server chặn đồng bộ và bảng xếp hạng (`EMAIL_NOT_VERIFIED`), app đưa về màn Xác thực email thay vì đăng xuất. Cờ xác thực, có mật khẩu, đã liên kết Google giữ trong `SessionStore`, CSDL không đổi.
- WebView của Turnstile là WebView duy nhất bật JavaScript và chỉ tải `challenges.cloudflare.com`.
- Bản release **luôn dùng TLS**. Bản debug chỉ cho kết nối không mã hóa tới emulator (`10.0.2.2`, `localhost`) hoặc IP LAN khai báo sẵn (`PlaintextPolicy`).
- Mọi SQL dùng tham số `?`; import CSV giới hạn 1 MB / 2000 dòng và ghi trong một giao dịch.

## 7. Kiểm thử

- `app/src/test/` — unit test JVM: toàn bộ `domain/rules`, đọc seed (`SeedFilesTest` kiểm tra mọi file JSON hợp lệ), ánh xạ lỗi gRPC, retry, ánh xạ đồng bộ.
- `app/src/androidTest/` — chạy trên emulator với SQLite thật: lược đồ, `SeedLoader`, DAO, các Service, `SyncManager`.
- CI (`.github/workflows/ci.yml`) chạy `lint testDebugUnitTest assembleDebug` cho mọi PR vào `main`.

## 8. Thiết kế

- Giao diện: [Figma v2](https://www.figma.com/design/exLWP8ZETekA11XOaD3K25/V2_App_English_Learning).
- `docs/design/` giữ file SVG gốc của icon chủ đề, minh họa và hình pixel; các `drawable/*.xml` tương ứng được sinh từ đó (dòng chú thích đầu mỗi file cho biết nguồn). `docs/design/fonts/` là giấy phép OFL của 3 font đi kèm app (Baloo 2, Lexend, Noto Sans) — phải giữ.
- `docs/diagrams/` chứa sơ đồ UML (use case, lớp, ERD, tuần tự, hoạt động, trạng thái, kiến trúc) dạng draw.io kèm ảnh PNG xuất từ đó; danh mục ở `docs/diagrams/README.md`.
