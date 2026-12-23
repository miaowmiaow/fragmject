package com.miaowmiaow.core.diagnostics.redaction

import com.miaowmiaow.core.diagnostics.crash.CrashStorageKeys

/**
 * 崩溃信封脱敏器。
 *
 * 规则在构造时一次性编译；引擎在安装阶段创建本类，崩溃线程只做字符串替换，
 * 不会在崩溃路径上首次编译正则。输出必须幂等：导出/预览前会再次调用。
 *
 * 只做确定性、低误伤的清洗；自由文本里的业务上下文（例如用户搜索词拼进异常 message）
 * 无法保证 100% 去除，因此 UI 必须让用户先预览再分享。
 */
class CrashRedactor {

    private val urlPattern = Regex("""(?i)\bhttps?://[^\s"'<>]+""")
    private val jsonSecretPattern = Regex(
        """(?i)("(?:access_token|refresh_token|id_token|token|password|passwd|pwd|secret|session|""" +
            """authorization|cookie|set-cookie|x-signature|signature)"\s*:\s*")([^"]*)(")""",
    )
    private val keyValueSecretPattern = Regex(
        """(?i)\b(access_token|refresh_token|id_token|token|password|passwd|pwd|secret|session|""" +
            """authorization|cookie|set-cookie|x-signature|signature)=([^&\s"',;}\]]+)""",
    )
    private val bearerPattern = Regex("""(?i)\b(Bearer|Basic)\s+[A-Za-z0-9._~+/=-]+""")
    private val pathPattern = Regex(
        """(?<![A-Za-z0-9:])/(?:data|storage|sdcard|mnt|system|proc|sys|vendor|apex|Users)/[^\s"'<>:]+""",
    )
    private val emailPattern = Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""")
    private val phonePattern = Regex("""(?<!\d)1[3-9]\d{9}(?!\d)""")

    /** 清洗自由文本；`null` 原样返回。 */
    fun redact(raw: String?): String? {
        if (raw == null) return null
        if (raw.isEmpty()) return raw
        var value = raw
        value = urlPattern.replace(value) { stripUrlQuery(it.value) }
        value = jsonSecretPattern.replace(value) { match ->
            match.groupValues[1] + REDACTED + match.groupValues[3]
        }
        value = keyValueSecretPattern.replace(value) { match ->
            match.groupValues[1] + "=" + REDACTED
        }
        value = bearerPattern.replace(value) { match ->
            match.groupValues[1] + " " + REDACTED
        }
        value = pathPattern.replace(value, PATH_PLACEHOLDER)
        value = emailPattern.replace(value, "<email>")
        value = phonePattern.replace(value, "<phone>")
        return value
    }

    /** 按 UTF-8 字节数截断，追加截断标记；不会切坏多字节字符。 */
    fun truncateUtf8(raw: String, maxBytes: Int): String {
        if (maxBytes <= 0) return TRUNCATED_MARKER
        val bytes = raw.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return raw
        val head = StringBuilder(minOf(raw.length, maxBytes))
        var used = 0
        var index = 0
        while (index < raw.length) {
            val codePoint = raw.codePointAt(index)
            val codePointBytes = utf8Length(codePoint)
            if (used + codePointBytes > maxBytes) break
            head.appendCodePoint(codePoint)
            used += codePointBytes
            index += Character.charCount(codePoint)
        }
        return head.append(TRUNCATED_MARKER).toString()
    }

    fun redactAndTruncate(raw: String?, maxBytes: Int): String? {
        if (raw == null) return null
        return truncateUtf8(redact(raw).orEmpty(), maxBytes)
    }

    private fun stripUrlQuery(raw: String): String {
        val withoutFragment = raw.substringBefore('#')
        val withoutQuery = withoutFragment.substringBefore('?')
        return if (withoutQuery.length > CrashStorageKeys.MAX_URL_LENGTH) {
            withoutQuery.take(CrashStorageKeys.MAX_URL_LENGTH) + "…"
        } else {
            withoutQuery
        }
    }

    private fun utf8Length(codePoint: Int): Int = when {
        codePoint <= 0x7F -> 1
        codePoint <= 0x7FF -> 2
        codePoint <= 0xFFFF -> 3
        else -> 4
    }

    private companion object {
        const val REDACTED = "<redacted>"
        const val PATH_PLACEHOLDER = "<path>"
        const val TRUNCATED_MARKER = "\n…<truncated>"
    }
}
