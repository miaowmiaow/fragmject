package com.miaowmiaow.core.diagnostics.exitinfo

/**
 * 系统退出轨迹（API 31+ `ApplicationExitInfo.getTraceInputStream`）是 protobuf 二进制。
 *
 * 不做完整 protobuf 解析：只提取其中长度足够的可打印 ASCII 片段（进程名、信号、
 * 时间、ANR/墓碑文本行），过滤控制字符与二进制噪声，避免把原始字节按 UTF-8
 * 落盘造成 JSON 膨胀与不可读内容。缺失/全部为二进制时返回 null，由调用方仅保留元数据。
 */
internal object ExitTraceSanitizer {

    private const val MIN_RUN_LENGTH = 4

    fun extract(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        val text = String(bytes, Charsets.UTF_8)
        val result = StringBuilder()
        val run = StringBuilder()
        fun flush() {
            if (run.length >= MIN_RUN_LENGTH) {
                val part = run.toString().trim()
                if (part.isNotEmpty()) {
                    if (result.isNotEmpty()) result.append('\n')
                    result.append(part)
                }
            }
            run.setLength(0)
        }
        for (char in text) {
            val printable = char == '\n' || char == '\r' || char == '\t' || char in ' '..'~'
            if (printable) {
                run.append(char)
            } else {
                flush()
            }
        }
        flush()
        return result.toString().takeIf { it.isNotBlank() }
    }
}
