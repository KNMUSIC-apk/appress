package com.knmusic.appress.ai

/** Chuỗi JSON an toàn để đặt vào request. */
internal fun jsonString(s: String): String {
    val sb = StringBuilder("\"")
    for (c in s) when {
        c == '"' -> sb.append("\\\"")
        c == '\\' -> sb.append("\\\\")
        c == '\n' -> sb.append("\\n")
        c == '\r' -> sb.append("\\r")
        c == '\t' -> sb.append("\\t")
        c < ' ' -> sb.append("\\u%04x".format(c.code))
        else -> sb.append(c)
    }
    return sb.append('"').toString()
}

/** Giá trị chuỗi đầu tiên của trường [field] trong JSON, đã giải mã escape. */
internal fun firstStringField(body: String, field: String): String? =
    stringFieldRegex(field).find(body)?.let { unescapeJson(it.groupValues[1]) }?.takeIf { it.isNotBlank() }

/** Mọi giá trị chuỗi của trường [field], theo thứ tự xuất hiện. */
internal fun allStringFields(body: String, field: String): List<String> =
    stringFieldRegex(field).findAll(body).map { unescapeJson(it.groupValues[1]) }.toList()

private fun stringFieldRegex(field: String) = Regex("\"$field\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

internal fun unescapeJson(s: String): String {
    val out = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c != '\\' || i + 1 >= s.length) {
            out.append(c)
            i++
            continue
        }
        when (val n = s[i + 1]) {
            'n' -> out.append('\n')
            't' -> out.append('\t')
            'r' -> out.append('\r')
            'b' -> out.append('\b')
            'f' -> out.append('\u000C')
            'u' -> if (i + 5 < s.length) {
                out.append(s.substring(i + 2, i + 6).toInt(16).toChar())
                i += 6
                continue
            } else {
                out.append(n)
            }
            else -> out.append(n)
        }
        i += 2
    }
    return out.toString()
}
