# AI Solver — Trợ lý giải câu hỏi trên màn hình

Ứng dụng Android (Kotlin, Jetpack Compose, Material 3). Bạn khoanh vùng câu hỏi trên màn hình, app đọc chữ trong vùng đó bằng OCR cục bộ, gửi nội dung cho một trong các nhà cung cấp AI (Groq, OpenRouter, OpenAI, Mistral, Gemini, DeepSeek) và hiển thị đáp án trong một bong bóng nổi trên ứng dụng khác.

> **Trạng thái:** mã nguồn đã đầy đủ các thành phần chính, nhưng **chưa được build APK và chưa chạy trên thiết bị** trong môi trường phát triển. Xem mục [Giới hạn đã biết](#giới-hạn-đã-biết). Các test logic thuần Kotlin chạy trên JVM trong GitHub Actions.

## Tính năng

- Nút **Chọn vùng câu hỏi** trong bong bóng nổi mở lớp phủ trong suốt. Kéo để khoanh vùng, kéo cạnh hoặc góc để chỉnh, kéo bên trong để di chuyển. Có **Hủy**, **Chọn lại** và **Xác nhận**.
- Chỉ vùng đã khoanh được chụp và cắt. App không phân tích toàn màn hình và không gửi ảnh chụp lên AI.
- AI chỉ được gọi sau khi bạn bấm **Xác nhận**.
- OCR cục bộ bằng ML Kit; không gửi ảnh màn hình lên mạng.
- Nhận diện câu hỏi và đáp án A–D trong vùng đã chọn. Nếu không nhận diện được cấu trúc câu hỏi, app gửi toàn bộ chữ trong vùng.
- Cache theo khóa câu hỏi: câu đã giải không gọi AI lại.
- AI trả về JSON `{"answer", "explanation", "confidence"}`. Độ tin cậy thấp vẫn hiện đáp án kèm nhãn "Độ tin cậy thấp" (không lưu cache). Nếu AI không chọn được vì thiếu dữ kiện, app nêu rõ thiếu gì và đề nghị quét lại vùng rõ hơn.
- Khi AI chưa chắc, mất mạng hoặc hết thời gian chờ, app tự thử lại tối đa 2 lần, mỗi lần chuyển sang nhà cung cấp tiếp theo đã bật (theo thứ tự ưu tiên). Chỉ dùng nhà cung cấp người dùng đã bật và có key, không tự chuyển sang model trả phí. Nút **Thử lại AI** và **Quét lại vùng** xuất hiện khi cần.
- Quét câu tiếp theo không cần bấm lại **Bắt đầu realtime**. Quyền chụp màn hình được giữ đến khi bạn bấm Dừng.
- Bong bóng nổi: kéo được, mở/thu panel, tạm dừng, dừng, đóng. Nhãn trạng thái hiện: Đang quét vùng, AI đang suy nghĩ, Sẵn sàng hoặc Tạm dừng. Đáp án hiện ngay trong bong bóng khi có.
- Thông báo thường trực khi đang giám sát.
- **Tự chọn đáp án** (tùy chọn, mặc định tắt). Sau khi AI trả lời, app tìm dòng A–D tương ứng trên màn hình bằng toạ độ OCR rồi gửi một cú chạm. Ba chế độ:
  - **Xác nhận**: hiện nút **Chọn đáp án X**, chỉ chạm khi bạn bấm.
  - **Tự động**: chạm sau độ trễ (0–3 giây) nếu điểm tin cậy đạt ngưỡng (60/75/90%). Dưới ngưỡng thì chỉ hỏi lại.
  - **Chỉ hiển thị**: không chạm.
- Chỉ chạm khi khớp chắc chắn: đúng một dòng mang nhãn đó, và chữ trên dòng khớp lựa chọn đã nhận diện. Câu tự luận không bao giờ được chạm.
- Nút **Dừng tự chọn** trong bong bóng hoặc màn Tự chọn: hủy đáp án đang chờ và tắt tự chọn.
- Màn **Tự chọn đáp án** có nút **Kiểm tra tọa độ**: khoanh câu hỏi để xem vòng tròn đánh dấu vị trí đáp án. Không chạm vào màn hình.

## Yêu cầu

- Android 10 trở lên (API 29).
- Android Studio mới nhất (hoặc JDK 17 + Gradle wrapper đi kèm).
- Ít nhất một API key từ: Groq, OpenRouter, OpenAI, Mistral, DeepSeek hoặc Gemini. Gemini có gói miễn phí tại [Google AI Studio](https://aistudio.google.com/app/apikey).

## Cấu trúc

```
app/src/main/java/com/knmusic/appress/
├── core/        # Logic thuần Kotlin, không phụ thuộc Android — có unit test
│   ├── TextNormalizer.kt     # Chuẩn hóa văn bản và khóa so sánh (bỏ dấu)
│   ├── QuestionDetector.kt   # Nhận diện câu hỏi và đáp án trắc nghiệm
│   ├── AnswerParser.kt       # Đọc và kiểm tra JSON từ AI
│   ├── AiClient.kt           # Timeout, retry có kiểm soát, một yêu cầu tại một thời điểm
│   ├── QuestionHistory.kt    # Cache và lịch sử câu đã giải
│   ├── RegionSelection.kt    # Tọa độ vùng chọn (0..1): vẽ, kéo, di chuyển, đổi cỡ
│   ├── OptionMatcher.kt      # Đổi đáp án A–D thành điểm chạm; chấm điểm và từ chối khi mơ hồ
│   ├── AutoSelectLog.kt      # Lịch sử tự chọn trong bộ nhớ
│   └── MonitorState.kt       # Trạng thái dùng chung cho service, overlay, UI
├── ai/                       # Nhà cung cấp AI, chuỗi ưu tiên, trạng thái lỗi
│   ├── ProviderChain.kt      # Thử theo thứ tự, lỗi/hết quota thì chuyển nhà cung cấp kế tiếp
│   ├── ProviderManager.kt    # Dựng nhà cung cấp từ cài đặt; lưu key; kiểm tra kết nối
│   ├── OpenAiCompatibleProvider.kt  # OpenAI, Groq, OpenRouter, Mistral, DeepSeek (API tương thích OpenAI)
│   ├── GeminiProvider.kt     # Gemini qua REST (generateContent)
│   ├── ModelCatalog.kt       # Tải danh sách model thật từ API của nhà cung cấp
│   └── ProviderHealth.kt     # Trạng thái lỗi, thời gian nghỉ, giới hạn còn lại
├── settings/                 # ProviderSettingsStore (cài đặt), SecretBox (mã hóa key), AutoSelectPrefs
├── accessibility/            # AutoSelectAccessibilityService: chỉ gửi cú chạm (dispatchGesture)
├── capture/                  # MediaProjection, ImageReader, lớp phủ chọn vùng, ImageCropper, ML Kit OCR
├── overlay/                  # Bong bóng nổi (WindowManager), TargetMarker (kiểm tra tọa độ)
└── ui/                       # Compose Material 3
    ├── MainActivity.kt       # Màn chính (dashboard) và điều hướng giữa các màn
    ├── Theme.kt              # Sáng/tối, màu nhấn, cỡ chữ, khung màn hình chung
    ├── Screens.kt            # Lịch sử, Hiệu năng, Giao diện
    ├── AutoSelectScreen.kt   # Tự chọn đáp án: quyền, chế độ, ngưỡng, độ trễ, kiểm tra, lịch sử
    └── SettingsScreen.kt     # Nhà cung cấp AI và API key
```

Xem thêm [ARCHITECTURE.md](ARCHITECTURE.md).

## Cấu hình nhà cung cấp AI

App không chứa API key. Bạn nhập key ngay trong app, ở **Cài đặt**:

1. Mở **Cài đặt** (từ thẻ cảnh báo, hoặc khi bấm **Bắt đầu realtime** lần đầu).
2. Mỗi nhà cung cấp có một thẻ riêng. Bấm **Cấu hình**, dán API key, rồi bấm **Lưu**. Lần đầu lưu key, nhà cung cấp tự được bật.
3. Bấm **Kiểm tra kết nối** để thử với key và model hiện tại. Thẻ hiện trạng thái: Hoạt động, Chưa kiểm tra, Hết quota, Key sai, Không phản hồi hoặc Lỗi.
4. Bấm **Tải danh sách model** để lấy model thật từ nhà cung cấp, rồi chạm để chọn. Model mặc định chỉ là gợi ý và có thể đã cũ.
5. Dùng **Bật** để tắt một nhà cung cấp mà không xóa key, và **Lên / Xuống** để đổi thứ tự: **Chính**, **Phụ**, rồi **Dự phòng**.

Khi đang giám sát, app thử nhà cung cấp **Chính** trước. Nếu nhà cung cấp đó lỗi, hết quota (429) hoặc không kết nối được, app tạm nghỉ nó và chuyển sang nhà cung cấp kế tiếp đang bật. Hết thời gian nghỉ, app thử lại nhà cung cấp đó. Key sai thì nghỉ cho đến khi bạn lưu hoặc kiểm tra lại key.

Giới hạn sử dụng chỉ hiện khi nhà cung cấp trả thông tin qua header `x-ratelimit-*` (OpenAI và Groq thường có). Nếu không, app ghi rõ là nhà cung cấp không trả thông tin.

Cách lưu key:

- Key được mã hóa AES-GCM bằng khóa trong Android Keystore và chỉ nằm trên máy này.
- Key không nằm trong APK, mã nguồn, log hay file build. Màn hình chỉ hiện 4 ký tự cuối.
- Bấm **Xóa key** để xóa khỏi máy. Gỡ app cũng xóa key.

## Cách dùng

1. Mở app, cấu hình ít nhất một nhà cung cấp (xem trên), rồi bấm **Bắt đầu realtime**.
2. Chấp nhận quyền chụp màn hình của Android. Mỗi lần bắt đầu đều cần cấp lại quyền.
3. Nếu chưa có quyền hiển thị trên ứng dụng khác, bấm **Cấp quyền** trong thẻ thông báo và bật quyền cho AI Solver.
4. Mở ứng dụng có câu hỏi. Chạm bong bóng **AI**, rồi bấm **Chọn vùng câu hỏi**.
5. Kéo để khoanh vùng câu hỏi. Chỉnh khung bằng các góc và cạnh nếu cần, rồi bấm **Xác nhận**. Bấm **Chọn lại** để vẽ lại, hoặc **Hủy** để thoát.
6. Đáp án hiện trong bong bóng. Muốn hỏi câu khác, lặp lại bước 4–5.

## Build và test

```bash
./gradlew testDebugUnitTest   # unit test
./gradlew assembleDebug       # APK debug: app/build/outputs/apk/debug/
```

GitHub Actions (`.github/workflows/android.yml`) chạy test, build APK debug và upload APK thành artifact `appress-debug-apk`.

## Quyền và bảo mật

- `SYSTEM_ALERT_WINDOW`: chỉ được cấp qua màn hình cài đặt của Android, app không tự bật.
- Chụp màn hình: người dùng phải đồng ý mỗi phiên. Notification thường trực luôn hiện khi đang giám sát.
- `AccessibilityService` (tùy chọn): chỉ dùng để gửi cú chạm khi bạn đã bật tự chọn và cấp quyền trợ năng trong cài đặt Android. Dịch vụ khai báo `canRetrieveWindowContent=false`, nên không đọc nội dung cửa sổ. Ứng dụng không tự bật quyền này.
- App không cố vượt FLAG_SECURE, DRM hay giới hạn chụp màn hình của Android.
- Ảnh màn hình chỉ được chụp trong vùng đã khoanh và xử lý cục bộ. Chỉ **văn bản câu hỏi** được gửi lên AI.
- API key do người dùng nhập và lưu trên máy. Đây là đánh đổi có chủ đích: không có key trong APK, nhưng key trên máy vẫn cần giữ kín. Nếu key bị lộ, hãy thu hồi key đó trong trang quản lý của nhà cung cấp và tạo key mới.

## Giới hạn đã biết

- **Chưa gọi API thật của nhà cung cấp từ môi trường phát triển.** Unit test chạy với server cục bộ (MockWebServer). Kết nối thật chỉ kiểm tra được khi có key hợp lệ, qua nút **Kiểm tra kết nối** trong app.
- **Tên model mặc định có thể đã cũ.** Nhà cung cấp thường đổi và thu hồi model. Dùng **Tải danh sách model** để chọn model đang có.
- **Độ trễ chưa đo trên máy thật.** Mục tiêu là vài giây từ lúc xác nhận vùng đến khi có đáp án. Màn **Hiệu năng** hiện số ms của OCR, AI và tổng để bạn đo. Thời gian phụ thuộc OCR trên máy và tốc độ nhà cung cấp; khi nhà cung cấp đầu chậm hơn 6 giây, app chuyển sang nhà cung cấp kế tiếp.
- **Vùng chọn quá rộng có thể lẫn nội dung khác.** OCR đọc mọi chữ trong vùng. Nếu không nhận diện được câu hỏi, app gửi toàn bộ chữ đó làm câu hỏi.
- **Nút Chọn vùng nằm trong panel của bong bóng.** Phải mở bong bóng trước. Chưa có nút nổi riêng luôn hiện.
- **Xoay màn hình khi đang chọn vùng.** Kích thước chụp được cập nhật khi bắt đầu quét lần sau, không cập nhật trực tiếp trên lớp phủ.
- **Có thể lấy khung hình cũ.** Bong bóng và lớp phủ bị ẩn trước khi chụp, app đợi 200 ms rồi lấy khung. Nếu màn hình chưa vẽ lại kịp, khung có thể còn nội dung cũ.
- **Chưa test trên thiết bị thật.** Quyền chụp màn hình, OCR, overlay và Keystore cần kiểm tra trên máy thật.
- Chưa có màn Giới thiệu và tùy chọn hiệu năng; các tùy chọn này hiện là giá trị mặc định trong code.
- Lịch sử chỉ lưu trong bộ nhớ, mất khi đóng app.
- Chưa gửi **ảnh** lên AI khi OCR không đủ (sơ đồ, hình vẽ). Hiện chỉ xử lý văn bản.
- Chưa có chế độ demo. Khi thiếu cấu hình, app báo lỗi, không trả về đáp án giả.
- Chưa đo hiệu năng thực tế trên Snapdragon 665.
- Trên Android 10–13, callback `MediaProjection.onStop` không được dùng. Nếu người dùng thu hồi quyền, app có thể không dừng ngay cho đến khi bấm Dừng.
- Lỗi mạng không tự thử lại. Bấm **Chọn vùng câu hỏi** lần nữa để quét lại.
- **Tự chọn: cú chạm chỉ xác nhận cử chỉ đã được gửi đi.** App không biết app đích có nhận cú chạm hay không. Màn hình được bảo vệ hoặc app chặn chạm nhân tạo có thể bỏ qua cú chạm mà không báo lỗi.
- **Tự chọn: có thể chạm nhầm nếu màn hình đổi trong lúc đếm ngược.** App chỉ kiểm tra lại kích thước màn hình, không quét lại nội dung trước khi chạm. Dùng chế độ Xác nhận nếu cần chắc chắn.
- **Tự chọn: OCR phải đọc đúng dạng "B. nội dung".** Nếu OCR đọc thành "B nội dung" hoặc gộp nhiều lựa chọn trên một dòng, app bỏ qua và không chạm.
- **Tự chọn: rủi ro chính sách.** Google Play hạn chế dùng AccessibilityService để tự động thao tác ngoài mục đích trợ năng, và nhiều bài thi trực tuyến cấm công cụ tự động. Bạn tự chịu trách nhiệm về cách dùng tính năng này.
- Tự chọn chưa được kiểm thử trên thiết bị thật. Tọa độ và cú chạm cần kiểm tra bằng **Kiểm tra tọa độ** trước khi dùng.
