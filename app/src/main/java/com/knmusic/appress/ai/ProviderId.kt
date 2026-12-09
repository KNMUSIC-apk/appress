package com.knmusic.appress.ai

/**
 * Các nhà cung cấp AI được hỗ trợ. [prefKey] là tiền tố lưu cài đặt; giữ nguyên "gemini"
 * để key đã lưu từ bản trước vẫn đọc được.
 */
enum class ProviderId(
    val label: String,
    val prefKey: String,
    val baseUrl: String,
    val defaultModel: String,
) {
    GROQ("Groq", "groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
    OPENROUTER("OpenRouter", "openrouter", "https://openrouter.ai/api/v1", "openrouter/auto"),
    OPENAI("OpenAI", "openai", "https://api.openai.com/v1", "gpt-4o-mini"),
    MISTRAL("Mistral", "mistral", "https://api.mistral.ai/v1", "mistral-small-latest"),
    GEMINI("Gemini", "gemini", GeminiProvider.DEFAULT_BASE_URL, GeminiProvider.DEFAULT_MODEL),
    // Thêm cuối danh sách để không đổi thứ tự ưu tiên của các nhà cung cấp đã có.
    DEEPSEEK("DeepSeek", "deepseek", "https://api.deepseek.com", "deepseek-chat"),
}
