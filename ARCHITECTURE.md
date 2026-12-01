# Kiến trúc AI Solver

## Luồng dữ liệu

```
[MainActivity] --(consent MediaProjection)--> [ScreenCaptureService]
                                                   │ mỗi 500–1000 ms
                                                   ▼
                              ImageReader (RGBA, 1/2 độ phân giải)
                                                   │
                                                   ▼
                    FrameProcessor: chữ ký 24×24 độ sáng ── không đổi ──> bỏ qua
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
                  QuestionHistory.find          AiClient.solve (một yêu cầu tại một lúc)
                         │                                  │ timeout, retry, lỗi phân loại
                         │                                  ▼
                         │                      AiProvider (GeminiProvider → REST generateContent, key từ ApiKeyStore)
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
| Nhà cung cấp AI | `ai/` | Không (`HttpURLConnection`) | Thêm nhà cung cấp mới bằng cách implement `AiProvider` |
| Cài đặt | `settings/` | Android Keystore | `ApiKeyStore`: API key mã hóa AES-GCM, tên model lưu thường |
| Giao diện | `ui/` | Compose | Chỉ đọc `MonitorState`, gọi service, màn Cài đặt |
| Ghép nối | `AppContainer` | Không | Khởi tạo thủ công các singleton; `init` trong `Application` |

## Quyết định quan trọng

- **Chữ ký khung hình trước OCR.** So sánh lưới 24×24 điểm sáng rẻ hơn OCR nhiều lần, nên OCR chỉ chạy khi màn hình đổi.
- **Ảnh không rời máy.** OCR chạy cục bộ; chỉ văn bản câu hỏi được gửi đi.
- **Một yêu cầu AI tại một thời điểm.** `AiClient` dùng `Mutex.tryLock`; yêu cầu thứ hai nhận `Busy`.
- **Không bịa đáp án.** Parser từ chối đáp án ngoài A–D, đáp án rỗng, độ tin cậy dưới 0.5.
- **Lỗi được phân loại.** `TIMEOUT`, `OFFLINE`, `NOT_CONFIGURED`, `UNKNOWN`. Chỉ `TIMEOUT` và `OFFLINE` được thử lại; `NOT_CONFIGURED` và lỗi dịch vụ thì không.
- **Không có DI framework.** `AppContainer` là đủ cho app nhỏ này.
- **API key do người dùng nhập, không đóng gói.** Key được mã hóa AES-GCM bằng khóa trong Android Keystore, rồi lưu trong SharedPreferences riêng của app. Provider đọc key mỗi lần gọi nên đổi key có hiệu lực ngay. Không có backend trung gian; đánh đổi là key nằm trên máy người dùng.
- **Không có key thì không giải.** `ScreenCaptureService` báo "Chưa nhập API key" và không gọi AI; nút Bắt đầu chuyển sang màn Cài đặt.
- **Gọi REST không cần SDK.** `GeminiProvider` dùng `HttpURLConnection`, header `x-goog-api-key`, và `responseMimeType: application/json`. Lỗi HTTP được ánh xạ sang thông báo tiếng Việt có hướng dẫn xử lý.

## Vòng đời tài nguyên

- `ScreenCaptureService.releaseCapture()` đóng `VirtualDisplay`, `ImageReader`, `MediaProjection` và hủy coroutine. Được gọi khi dừng và khi `onDestroy`.
- Mỗi `Image` được `close()` trong `finally`. Mỗi `Bitmap` OCR được `recycle()` trong `finally`.
- `FloatingOverlayService` tự dừng khi trạng thái chuyển về `IDLE` và gỡ view khỏi `WindowManager`.
