# Kiến trúc AI Solver

## Luồng dữ liệu

```
[MainActivity] --(consent MediaProjection)--> [ScreenCaptureService]
                                                   │ bong bóng → "Chọn vùng câu hỏi" (ACTION_SCAN)
                                                   ▼
                              RegionSelectionOverlay (WindowManager, trong suốt)
                              RegionSelectionController: vẽ, kéo, đổi cỡ → NormRect (0..1)
                                                   │ Xác nhận (hủy scan cũ nếu đang chạy)
                                                   ▼
                              ImageReader (RGBA, 1/2 độ phân giải) → acquireLatestImage
                                                   │
                                                   ▼
                              ImageCropper: chỉ đọc pixel trong NormRect → Bitmap
                                                   │
                                                   ▼
                    TextRecognizer (ML Kit, cục bộ) → văn bản
                                                   │
                                                   ▼
                    QuestionDetector → DetectedQuestion (hoặc toàn bộ chữ trong vùng)
                                                   │
                         ┌─────── đã có trong cache? ───────┐
                         │ có                               │ chưa
                         ▼                                  ▼
                  QuestionHistory.find          AiClient.solve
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
| Logic nghiệp vụ | `core/` | Không | Có unit test; chạy trên JVM. Gồm `RegionSelectionController` |
| Hệ thống & phần cứng | `capture/`, `overlay/` | Có | Service, MediaProjection, WindowManager, `ImageCropper`, `RegionSelectionOverlay` |
| Nhà cung cấp AI | `ai/` | Không (`HttpURLConnection`) | `ProviderChain` gom nhiều `AiProvider`; `ProviderHealth` giữ trạng thái lỗi |
| Cài đặt | `settings/` | Android Keystore | `ProviderSettingsStore`: key mã hóa AES-GCM (`SecretBox`); model, bật/tắt, thứ tự lưu thường |
| Giao diện | `ui/` | Compose | Chỉ đọc `MonitorState` và `ProviderHealth`; gọi `ProviderManager`; màn Cài đặt trong `SettingsScreen.kt` |
| Ghép nối | `AppContainer` | Không | Khởi tạo thủ công các singleton; `init` trong `Application` |

## Quyết định quan trọng

- **Chỉ xử lý vùng đã chọn.** Không quét toàn màn hình. Vùng được lưu dạng tỷ lệ 0..1 nên không đổi khi độ phân giải hoặc xoay màn hình thay đổi.
- **Ảnh không rời máy.** OCR chạy cục bộ; chỉ văn bản câu hỏi được gửi đi, và chỉ sau khi người dùng bấm Xác nhận.
- **Quét mới hủy quét cũ.** Mỗi lần xác nhận vùng mới hủy `scanJob` đang chạy. Kết quả OCR hoặc AI của lần cũ bị bỏ qua nhờ `ensureActive()`. Lệnh HTTP đang chờ không bị cắt, nên kết quả cũ chỉ bị loại chứ không dừng ngay.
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

- `ScreenCaptureService.releaseCapture()` đóng lớp phủ chọn vùng, hủy `scanJob`, rồi đóng `VirtualDisplay`, `ImageReader`, `MediaProjection`. Được gọi khi dừng và khi `onDestroy`.
- `syncCaptureSize()` tạo lại `ImageReader` và gọi `VirtualDisplay.resize` khi kích thước đổi (xoay màn hình). Reader cũ được đóng.
- Mỗi `Image` được `close()` trong `finally`. Mỗi `Bitmap` cắt và OCR được `recycle()` trong `finally`.
- `FloatingOverlayService` tự dừng khi trạng thái chuyển về `IDLE` và gỡ view khỏi `WindowManager`. Bong bóng được ẩn khi `MonitorUiState.capturing` là true để không lọt vào ảnh chụp.
