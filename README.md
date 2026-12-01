# AI Solver — Trợ lý giải câu hỏi trên màn hình

Ứng dụng Android (Kotlin, Jetpack Compose, Material 3) theo dõi màn hình, tự nhận diện câu hỏi (tiếng Việt và tiếng Anh), gửi nội dung cho Gemini Flash và hiển thị đáp án trong một bong bóng nổi trên ứng dụng khác.

> **Trạng thái:** mã nguồn đã đầy đủ các thành phần chính, nhưng **chưa được build APK và chưa chạy trên thiết bị** trong môi trường phát triển. Xem mục [Giới hạn đã biết](#giới-hạn-đã-biết). Các test logic thuần Kotlin đã chạy và pass (37/37).

## Tính năng

- Chụp màn hình qua `MediaProjection`, khoảng 1 khung/giây, tăng lên 2 khung/giây khi màn hình thay đổi.
- So sánh khung hình để bỏ qua OCR khi màn hình không đổi.
- OCR cục bộ bằng ML Kit; không gửi ảnh màn hình lên mạng.
- Nhận diện câu hỏi và đáp án A–D; bỏ qua giao diện thông thường như "Tìm kiếm", "Cài đặt".
- Cache theo khóa câu hỏi: câu đã giải không gọi AI lại.
- AI trả về JSON `{"answer", "explanation", "confidence"}`. Nếu đề thiếu dữ kiện hoặc độ tin cậy thấp, app báo "chưa đủ thông tin" thay vì bịa đáp án.
- Bong bóng nổi: kéo được, mở/thu panel, tạm dừng, dừng, đóng.
- Thông báo thường trực khi đang giám sát.

## Yêu cầu

- Android 10 trở lên (API 29).
- Android Studio mới nhất (hoặc JDK 17 + Gradle wrapper đi kèm).
- Một API key Gemini (miễn phí, lấy tại [Google AI Studio](https://aistudio.google.com/app/apikey)).

## Cấu trúc

```
app/src/main/java/com/knmusic/appress/
├── core/        # Logic thuần Kotlin, không phụ thuộc Android — có unit test
│   ├── TextNormalizer.kt     # Chuẩn hóa văn bản và khóa so sánh (bỏ dấu)
│   ├── QuestionDetector.kt   # Nhận diện câu hỏi và đáp án trắc nghiệm
│   ├── AnswerParser.kt       # Đọc và kiểm tra JSON từ AI
│   ├── AiClient.kt           # Timeout, retry có kiểm soát, một yêu cầu tại một thời điểm
│   ├── QuestionHistory.kt    # Cache và lịch sử câu đã giải
│   ├── FrameSignature.kt     # So sánh khung hình rẻ, trước khi OCR
│   └── MonitorState.kt       # Trạng thái dùng chung cho service, overlay, UI
├── ai/GeminiProvider.kt      # Gemini qua REST (generateContent), không cần SDK
├── settings/ApiKeyStore.kt   # Lưu API key và tên model, mã hóa trên máy
├── capture/                  # MediaProjection, ImageReader, ML Kit OCR
├── overlay/                  # Bong bóng nổi (WindowManager)
└── ui/MainActivity.kt        # Giao diện Compose, gồm màn Cài đặt
```

Xem thêm [ARCHITECTURE.md](ARCHITECTURE.md).

## Nhập API key Gemini

App không chứa API key. Bạn nhập key ngay trong app:

1. Lấy key tại [Google AI Studio](https://aistudio.google.com/app/apikey).
2. Mở app, bấm **Cài đặt** (ở thẻ cảnh báo, hoặc khi bấm **Bắt đầu realtime** lần đầu).
3. Dán key vào ô **API key**, bấm **Hiện** nếu muốn xem lại, rồi bấm **Lưu**.
4. Bấm **Kiểm tra kết nối**. Dòng "Kết nối thành công" nghĩa là key và model đều dùng được.

Cách lưu key:

- Key được mã hóa bằng Android Keystore (`EncryptedSharedPreferences`) và chỉ nằm trên máy này.
- Key không nằm trong APK, mã nguồn, log hay file build.
- Bấm **Xóa key** để xóa khỏi máy. Gỡ app cũng xóa key.

Tên model mặc định là `gemini-3.8-flash`, theo tài liệu REST của Google. Nếu kiểm tra báo lỗi 404 hoặc 400 về model, hãy đổi tên model trong Cài đặt theo [danh sách model hiện tại](https://ai.google.dev/gemini-api/docs/models).

## Cách dùng

1. Mở app, nhập API key (xem trên), rồi bấm **Bắt đầu realtime**.
2. Chấp nhận quyền chụp màn hình của Android. Mỗi lần bắt đầu đều cần cấp lại quyền.
3. Nếu chưa có quyền hiển thị trên ứng dụng khác, bấm **Cấp quyền** trong thẻ thông báo và bật quyền cho AI Solver.
4. Mở ứng dụng có câu hỏi. Đáp án hiện trong bong bóng nổi.

## Build và test

```bash
./gradlew testDebugUnitTest   # unit test
./gradlew assembleDebug       # APK debug: app/build/outputs/apk/debug/
```

GitHub Actions (`.github/workflows/android.yml`) chạy test, build APK debug và upload APK thành artifact `appress-debug-apk`.

## Quyền và bảo mật

- `SYSTEM_ALERT_WINDOW`: chỉ được cấp qua màn hình cài đặt của Android, app không tự bật.
- Chụp màn hình: người dùng phải đồng ý mỗi phiên. Notification thường trực luôn hiện khi đang giám sát.
- App không dùng `AccessibilityService` và không cố vượt FLAG_SECURE, DRM hay giới hạn chụp màn hình của Android.
- Ảnh màn hình chỉ được xử lý cục bộ. Chỉ **văn bản câu hỏi** được gửi lên AI.
- API key do người dùng nhập và lưu trên máy. Đây là đánh đổi có chủ đích: không có key trong APK, nhưng key trên máy vẫn cần giữ kín. Nếu key bị lộ, hãy xóa key đó trong Google AI Studio và tạo key mới.

## Giới hạn đã biết

- **Chưa gọi Gemini thật từ môi trường phát triển.** Test provider chạy với server cục bộ; kết nối thật chỉ được kiểm tra khi có key hợp lệ (nút **Kiểm tra kết nối** trong app).
- **Chưa test trên thiết bị thật.** Quyền chụp màn hình, OCR và overlay cần kiểm tra trên máy thật.
- Màn Cài đặt chỉ có API key và tên model. Chưa có Giới thiệu và tùy chọn hiệu năng; các tùy chọn này hiện là giá trị mặc định trong code.
- Lịch sử chỉ lưu trong bộ nhớ, mất khi đóng app.
- Chưa gửi **ảnh** lên AI khi OCR không đủ (sơ đồ, hình vẽ). Hiện chỉ xử lý văn bản.
- Chưa có chế độ demo. Khi thiếu cấu hình, app báo lỗi, không trả về đáp án giả.
- Chưa đo hiệu năng thực tế trên Snapdragon 665. Chưa có cơ chế giảm FPS khi máy quá tải.
- Trên Android 10–13, callback `MediaProjection.onStop` không được dùng. Nếu người dùng thu hồi quyền, app có thể không dừng ngay cho đến khi bấm Dừng.
- Overlay có thể bị OCR lại nếu nội dung hiển thị giống câu hỏi. Hiện chưa có bộ lọc riêng cho overlay.
- Mỗi câu hỏi lỗi mạng sẽ không tự thử lại khi màn hình không đổi.
