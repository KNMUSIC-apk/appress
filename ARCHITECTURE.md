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
                         │                        ├─ OpenAiCompatibleProvider (OpenAI, Groq, OpenRouter, Mistral, DeepSeek)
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

Nhánh tự chọn (chỉ khi người dùng bật, có quyền trợ năng, và không ở chế độ Chỉ hiển thị):

  TextRecognizer: dòng OCR + khung bao ──> OptionMatcher.match(answer, lines, CaptureFrame)
                                              │ đúng một dòng khớp nhãn và nội dung
                                              ▼
                              AutoSelectPolicy: điểm = độ tin cậy AI × độ khớp chữ
                                              │ ASK (Xác nhận, hoặc Tự động dưới ngưỡng)
                                              │ TAP (Tự động đạt ngưỡng, sau độ trễ)
                                              ▼
                              performPick: kiểm tra lại (bật, xoay màn hình, dịch vụ, lặp)
                                              ▼
                    AutoSelectAccessibilityService.tap ──> dispatchGesture ──> app đích
                                              ▼
                              AutoSelectLog (lịch sử, StateFlow)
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
- **Không bịa đáp án, không dừng cứng.** Parser từ chối đáp án ngoài A–D và JSON sai định dạng. Đáp án rỗng thành `Missing` (thiếu dữ kiện, cần quét lại). Độ tin cậy dưới 0.5 không bị loại mà thành `Answer.lowConfidence`. `AiClient` thử lại tối đa 2 lần khi kết quả chưa chắc, lỗi mạng hoặc timeout; mỗi lần thử bắt đầu từ nhà cung cấp kế tiếp trong danh sách đã bật (`rotatedFrom`), không gọi model trả phí mới. Lỗi cấu hình và lỗi dịch vụ không thử lại. Trạng thái (`ScanPhase`) cho overlay biết đang ở bước nào và có nên hiện Thử lại AI / Quét lại vùng.
- **Chỉ chạm khi khớp chắc chắn.** `OptionMatcher` yêu cầu đúng một dòng OCR mang nhãn đáp án và chữ khớp lựa chọn đã nhận diện (Jaccard ≥ 0.6). Điểm chạm là tâm dòng, đổi từ toạ độ ảnh cắt sang toạ độ màn hình theo `NormRect`.
- **Tự chọn là lớp tách biệt, không ảnh hưởng đường hiển thị.** Đáp án luôn hiện trên overlay; nhánh tự chọn chỉ thêm một bước sau khi có đáp án. Tắt tính năng thì app hoạt động như trước.
- **Quyền trợ năng chỉ để chạm.** `canRetrieveWindowContent=false`: dịch vụ không đọc cây giao diện, mọi nội dung vẫn đến từ ảnh chụp vùng đã chọn. Kết quả `dispatchGesture` chỉ cho biết cử chỉ đã được gửi; không suy ra app đích đã nhận.
- **Dừng khẩn cấp tắt hẳn.** Nút Dừng đặt `enabled = false` trong cài đặt. `performPick` kiểm tra lại cờ này ngay trước khi chạm, nên cả đếm ngược đang chạy cũng bị hủy.
- **Lỗi được phân loại.** `TIMEOUT`, `OFFLINE`, `NOT_CONFIGURED`, `UNKNOWN`. Chỉ `TIMEOUT` và `OFFLINE` được thử lại; `NOT_CONFIGURED` và lỗi dịch vụ thì không.
- **Không có DI framework.** `AppContainer` là đủ cho app nhỏ này.
- **API key do người dùng nhập, không đóng gói.** Mỗi nhà cung cấp có key riêng, được mã hóa AES-GCM bằng khóa trong Android Keystore (`SecretBox`) và lưu trong SharedPreferences của app. Provider đọc key và model mỗi lần gọi nên thay đổi có hiệu lực ngay. Không có backend trung gian; đánh đổi là key nằm trên máy người dùng.
- **Fallback theo chuỗi, không thử lại cả chuỗi.** `ProviderChain` thử từng nhà cung cấp theo thứ tự. Lỗi được phân loại (`FailureReason`) để quyết định thời gian nghỉ: 429 theo `Retry-After` (mặc định 60 giây), 5xx và mất mạng 30 giây, key sai đến khi key đổi, lỗi model 60 giây, bị chặn nội dung thì không nghỉ. mỗi nhà cung cấp có tối đa 4 giây kết nối và 6 giây chờ đọc (timeout phải nằm ở tầng HTTP, vì `withTimeout` không cắt được lệnh gọi đang block); `AiClient` thử tối đa 3 lần (lần đầu và 2 lần thử lại), tất cả trong ngân sách 7 giây cho cả lượt; hết ngân sách thì dừng thử. Cộng với chụp và OCR, lượt thường dưới 10 giây.
- **Một API tương thích OpenAI cho năm nhà cung cấp.** OpenAI, Groq, OpenRouter, Mistral và DeepSeek đều dùng `/chat/completions` với `Authorization: Bearer`, nên dùng chung `OpenAiCompatibleProvider` với base URL khác nhau. Gemini có REST riêng nên giữ `GeminiProvider`.
- **Không có key thì không giải.** `ScreenCaptureService` kiểm tra `ProviderManager.hasUsable()` và báo trong trạng thái; nút Bắt đầu chuyển sang màn Cài đặt.
- **Giới hạn chỉ hiện khi có dữ liệu thật.** `limitFrom` chỉ đọc `x-ratelimit-*`. Nhà cung cấp không trả header thì UI nói rõ là không có thông tin.
- **Gọi HTTP không cần SDK.** `httpCall` dùng `HttpURLConnection`. Unit test dùng MockWebServer vì `com.sun.net.httpserver` không có trên classpath unit test của Android.

## Vòng đời tài nguyên

- `ScreenCaptureService.releaseCapture()` đóng lớp phủ chọn vùng, hủy `scanJob`, rồi đóng `VirtualDisplay`, `ImageReader`, `MediaProjection`. Được gọi khi dừng và khi `onDestroy`.
- `syncCaptureSize()` tạo lại `ImageReader` và gọi `VirtualDisplay.resize` khi kích thước đổi (xoay màn hình). Reader cũ được đóng.
- Mỗi `Image` được `close()` trong `finally`. Mỗi `Bitmap` cắt và OCR được `recycle()` trong `finally`.
- `FloatingOverlayService` tự dừng khi trạng thái chuyển về `IDLE` và gỡ view khỏi `WindowManager`. Bong bóng được ẩn khi `MonitorUiState.capturing` là true để không lọt vào ảnh chụp.
