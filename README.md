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
- Một dự án Firebase (để gọi Gemini; xem bên dưới).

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
├── ai/GeminiProvider.kt      # Gemini Flash qua Firebase AI Logic
├── capture/                  # MediaProjection, ImageReader, ML Kit OCR
├── overlay/                  # Bong bóng nổi (WindowManager)
└── ui/MainActivity.kt        # Giao diện Compose
```

Xem thêm [ARCHITECTURE.md](ARCHITECTURE.md).

## Cài đặt Firebase (bắt buộc để nhận đáp án)

App không chứa API key. Gemini được gọi qua **Firebase AI Logic**, nên cần cấu hình Firebase:

1. Vào [Firebase console](https://console.firebase.google.com/), tạo project (hoặc dùng project có sẵn).
2. Thêm ứng dụng Android với package name **`com.knmusic.appress`**.
3. Tải file `google-services.json` và đặt vào `app/google-services.json`. File này **không được commit** lên GitHub (đã có trong `.gitignore`).
4. Trong Firebase console, vào **Build → AI Logic → Get started**, chọn **Gemini Developer API** và bật dịch vụ.
5. Khuyến nghị:
   - Bật **App Check** (Play Integrity) để chỉ app chính thức gọi được API.
   - Trong Google Cloud Console → **APIs & Services → Credentials**, giới hạn API key của Android app: chỉ cho phép Firebase AI Logic API, kèm package name và SHA-1 của bản build.
6. Build lại app. Nếu thiếu cấu hình, màn hình sẽ hiện **"AI chưa được cấu hình"** thay vì trả về đáp án giả.

Model mặc định là `gemini-3.5-flash` (xem `GeminiProvider.MODEL`). Trước khi phát hành, hãy kiểm tra lại tên model trong tài liệu Firebase AI Logic.

## Cách dùng

1. Mở app, bấm **Bắt đầu realtime**.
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

## Giới hạn đã biết

- **Chưa build và chưa test trên thiết bị.** Phiên bản AGP, Compose BOM, ML Kit và Firebase BoM (`34.4.0`) cần được kiểm tra lại khi build đầu tiên.
- Chưa có màn hình Cài đặt, Giới thiệu và Hiệu năng riêng. Các tùy chọn này hiện là giá trị mặc định trong code.
- Lịch sử chỉ lưu trong bộ nhớ, mất khi đóng app.
- Chưa gửi **ảnh** lên AI khi OCR không đủ (sơ đồ, hình vẽ). Hiện chỉ xử lý văn bản.
- Chưa có chế độ demo. Khi thiếu cấu hình, app báo lỗi, không trả về đáp án giả.
- Chưa đo hiệu năng thực tế trên Snapdragon 665. Chưa có cơ chế giảm FPS khi máy quá tải.
- Trên Android 10–13, callback `MediaProjection.onStop` không được dùng. Nếu người dùng thu hồi quyền, app có thể không dừng ngay cho đến khi bấm Dừng.
- Overlay có thể bị OCR lại nếu nội dung hiển thị giống câu hỏi. Hiện chưa có bộ lọc riêng cho overlay.
- Mỗi câu hỏi lỗi mạng sẽ không tự thử lại khi màn hình không đổi.
