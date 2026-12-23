package com.miaowmiaow.core.diagnostics.crash

import com.miaowmiaow.core.diagnostics.redaction.CrashRedactor

/** 把信封编码为不超过单文件上限的 JSON；超限时逐级收缩堆栈/轨迹并保留可定位字段。 */
internal object CrashEnvelopeEncoder {

    fun encodeWithinLimit(
        envelope: CrashEnvelope,
        codec: CrashJsonCodec,
        redactor: CrashRedactor,
    ): String? {
        val candidates = buildList {
            add(envelope)
            add(
                envelope.copy(
                    exception = envelope.exception?.let { exception ->
                        exception.copy(stack = exception.stack?.let { redactor.truncateUtf8(it, SHRUNK_TEXT_BYTES) })
                    },
                    exitInfo = envelope.exitInfo?.let { exit ->
                        exit.copy(
                            description = exit.description?.let { redactor.truncateUtf8(it, SHRUNK_DESCRIPTION_BYTES) },
                            trace = exit.trace?.let { redactor.truncateUtf8(it, SHRUNK_TEXT_BYTES) },
                        )
                    },
                ),
            )
            add(
                envelope.copy(
                    exception = envelope.exception?.copy(stack = null),
                    exitInfo = envelope.exitInfo?.copy(trace = null),
                ),
            )
            add(
                envelope.copy(
                    exception = envelope.exception?.copy(message = null, stack = null),
                    exitInfo = envelope.exitInfo?.copy(description = null, trace = null),
                ),
            )
        }
        candidates.forEach { candidate ->
            try {
                return codec.encode(candidate)
            } catch (_: CrashFormatException) {
                // 超限：尝试下一档更小的候选。
            } catch (_: Throwable) {
                return null
            }
        }
        return null
    }

    private const val SHRUNK_TEXT_BYTES = 12 * 1024
    private const val SHRUNK_DESCRIPTION_BYTES = 512
}
