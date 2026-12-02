# Kiến trúc AI Solver

## Luồng dữ liệu

```
[MainActivity] --(consent MediaProjection)--> [ScreenCaptureService]
                                                   │ mỗi 250 ms (500 ms khi yên)
                                                   ▼
                              ImageReader (RGBA, 1/2 độ phân giải)
                                                   │
                                                   ▼
                    FrameProcessor: chữ ký 32×32 độ sáng ── không đổi ──> bỏ qua
                                                   │ đổi đáng kể
                                                   ▼
                    TextRecognizer (ML Kit, cục bộ) → văn bản
                                                   │
                                                   ▼
                    QuestionDetector → DetectedQuestion (hoặc bỏ qua)
                                                   │
                         ┌─────── đã có trong cache? ───────┐
                         │ có                               │ chưa
                         ▼                                  ▼
                  QuestionHistory.find          AiClient.solve (câu mới hủy lời giải cũ)
                         │                                  │ timeout, phân loại lỗi
                         │                                  ▼
                         │                      ProviderChain (AiProvider): thử theo thứ tự ưu tiên,
                         │                        bỏ qua nhà cung cấp đang nghỉ
                         │                        ├─ OpenAiCompatibleProvider (OpenAI, Groq, OpenRouter, Mistral)
                         │                        └─ GeminiProvider (REST generateContent)
                         │                        key và model đọc từ ProviderSettingsStore
                         │                                  │ văn bản thô
                         │                                  ▼
                         │                      AnswerParser → Answer | Unclear
                         └──────────────┬───────────────────┘
                                        ▼
                                MonitorState (StateFlow)
                                   │             │
                                   ▼             ▼
                    FloatingOverlayService     MainActivity (Compose)
```

## Phân lớp

| Lớp | Thư mục | Phụ thuộc Android | Ghi chú |
|---|---|---|---|
| Logic nghiệp vụ | `core/` | Không | Có unit test; chạy trên JVM |
| Hệ thống & phần cứng | `capture/`, `overlay/` | Có | Service, MediaProjection, WindowManager |
| Nhà cung cấp AI | `ai/` | Không (`HttpURLConnection`) | `ProviderChain` gom nhiều `AiProvider`; `ProviderHealth` giữ trạng thái lỗi |
| Cài đặt | `settings/` | Android Keystore | `ProviderSettingsStore`: key mã hóa AES-GCM (`SecretBox`); model, bật/tắt, thứ tự lưu thường |
| Giao diện | `ui/` | Compose | Chỉ đọc `MonitorState` và `ProviderHealth`; gọi `ProviderManager`; màn Cài đặt trong `SettingsScreen.kt` |
| Ghép nối | `AppContainer` | Không | Khởi tạo thủ công các singleton; `init` trong `Application` |

## Quyết định quan trọng

- **Chữ ký khung hình trước OCR.** So sánh lưới 32×32 điểm sáng rẻ hơn OCR nhiều lần, nên OCR chỉ chạy khi màn hình đổi.
- **Ảnh không rời máy.** OCR chạy cục bộ; chỉ văn bản câu hỏi được gửi đi.
- **Câu mới luôn thắng.** Khi câu hỏi đổi, service hủy lời giải đang chờ thay vì bỏ câu mới. Lời giải chỉ được gửi sau 400 ms chữ ổn định, nên câu đang hiện dần không tốn lượt AI. Đáp án cũ không ghi đè câu mới vì `ensureActive()` chặn cập nhật sau khi hủy.
- **Không bịa đáp án.** Parser từ chối đáp án ngoài A–D, đáp án rỗng, độ tin cậy dưới 0.5.
- **Lỗi được phân loại.** `TIMEOUT`, `OFFLINE`, `NOT_CONFIGURED`, `UNKNOWN`. Chỉ `TIMEOUT` và `OFFLINE` được thử lại; `NOT_CONFIGURED` và lỗi dịch vụ thì không.
- **Không có DI framework.** `AppContainer` là đủ cho app nhỏ này.
- **API key do người dùng nhập, không đóng gói.** Mỗi nhà cung cấp có key riêng, được mã hóa AES-GCM bằng khóa trong Android Keystore (`SecretBox`) và lưu trong SharedPreferences của app. Provider đọc key và model mỗi lần gọi nên thay đổi có hiệu lực ngay. Không có backend trung gian; đánh đổi là key nằm trên máy người dùng.
- **Fallback theo chuỗi, không thử lại cả chuỗi.** `ProviderChain` thử từng nhà cung cấp theo thứ tự. Lỗi được phân loại (`FailureReason`) để quyết định thời gian nghỉ: 429 theo `Retry-After` (mặc định 60 giây), 5xx và mất mạng 30 giây, key sai đến khi key đổi, lỗi model 60 giây, bị chặn nội dung thì không nghỉ. mỗi nhà cung cấp có tối đa 4 giây kết nối và 6 giây chờ đọc (timeout phải nằm ở tầng HTTP, vì `withTimeout` không cắt được lệnh gọi đang block); `AiClient` dùng `maxAttempts = 1` và chốt 20 giây cho cả lượt.
- **Một API tương thích OpenAI cho bốn nhà cung cấp.** OpenAI, Groq, OpenRouter và Mistral đều dùng `/chat/completions` với `Authorization: Bearer`, nên dùng chung `OpenAiCompatibleProvider` với base URL khác nhau. Gemini có REST riêng nên giữ `GeminiProvider`.
- **Không có key thì không giải.** `ScreenCaptureService` kiểm tra `ProviderManager.hasUsable()` và báo trong trạng thái; nút Bắt đầu chuyển sang màn Cài đặt.
- **Giới hạn chỉ hiện khi có dữ liệu thật.** `limitFrom` chỉ đọc `x-ratelimit-*`. Nhà cung cấp không trả header thì UI nói rõ là không có thông tin.
- **Gọi HTTP không cần SDK.** `httpCall` dùng `HttpURLConnection`. Unit test dùng MockWebServer vì `com.sun.net.httpserver` không có trên classpath unit test của Android.

## Vòng đời tài nguyên

- `ScreenCaptureService.releaseCapture()` đóng `VirtualDisplay`, `ImageReader`, `MediaProjection` và hủy coroutine. Được gọi khi dừng và khi `onDestroy`.
- Mỗi `Image` được `close()` trong `finally`. Mỗi `Bitmap` OCR được `recycle()` trong `finally`.
- `FloatingOverlayService` tự dừng khi trạng thái chuyển về `IDLE` và gỡ view khỏi `WindowManager`.
