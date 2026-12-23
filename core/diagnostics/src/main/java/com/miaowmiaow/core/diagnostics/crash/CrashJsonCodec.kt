package com.miaowmiaow.core.diagnostics.crash

/**
 * 崩溃信封的 JSON 编解码。
 *
 * 编码手写（崩溃路径不反射、不依赖序列化框架），解码用 Android 自带的
 * `org.json` 解析固定字段；不引入额外运行时依赖，也不需要额外的 R8 keep 规则。
 */
internal class CrashJsonCodec {

    fun encode(envelope: CrashEnvelope): String = buildString(512) {
        append("{\"schema\":").append(envelope.schema)
        append(",\"crashId\":").appendJson(envelope.crashId)
        append(",\"capturedAt\":").append(envelope.capturedAtMillis)
        append(",\"source\":").appendJson(envelope.source.name)
        append(",\"kind\":").appendJson(envelope.kind.name)
        append(",\"app\":{")
        append("\"versionName\":").appendJson(envelope.app.versionName)
        append(",\"versionCode\":").append(envelope.app.versionCode)
        append(",\"buildType\":").appendJson(envelope.app.buildType)
        append(",\"buildId\":").appendJson(envelope.app.buildId)
        append("},\"device\":{")
        append("\"manufacturer\":").appendJson(envelope.device.manufacturer)
        append(",\"model\":").appendJson(envelope.device.model)
        append(",\"sdkInt\":").append(envelope.device.sdkInt)
        append(",\"abis\":[")
        envelope.device.abis.forEachIndexed { index, abi ->
            if (index > 0) append(',')
            appendJson(abi)
        }
        append("]},\"process\":{")
        append("\"name\":").appendJson(envelope.process.name)
        append(",\"pid\":").append(envelope.process.pid)
        append(",\"threadName\":").appendJson(envelope.process.threadName)
        append(",\"threadId\":").append(envelope.process.threadId)
        append(",\"foreground\":").append(envelope.process.foreground)
        append('}')
        envelope.exception?.let { exception ->
            append(",\"exception\":{")
            append("\"class\":").appendJson(exception.className)
            append(",\"message\":").appendJsonOrNull(exception.message)
            append(",\"stack\":").appendJsonOrNull(exception.stack)
            append('}')
        }
        envelope.exitInfo?.let { exit ->
            append(",\"exitInfo\":{")
            append("\"reason\":").appendJson(exit.reason)
            append(",\"status\":").append(exit.status)
            append(",\"description\":").appendJsonOrNull(exit.description)
            append(",\"timestamp\":").append(exit.timestampMillis)
            append(",\"trace\":").appendJsonOrNull(exit.trace)
            append('}')
        }
        append('}')
    }.also { ensureSize(it) }

    fun decode(json: String): CrashEnvelope = try {
        decodeInternal(json)
    } catch (error: CrashFormatException) {
        throw error
    } catch (error: Exception) {
        throw CrashFormatException("invalid crash json", error)
    }

    private fun decodeInternal(json: String): CrashEnvelope {
        val root = org.json.JSONObject(json)
        val schema = root.optInt("schema", -1)
        if (schema != CrashEnvelope.SCHEMA_VERSION) {
            throw CrashFormatException("unsupported crash schema: $schema")
        }
        val app = root.requireObject("app")
        val device = root.requireObject("device")
        val process = root.requireObject("process")
        val exception = root.optObject("exception")?.let { obj ->
            CrashExceptionInfo(
                className = obj.requireString("class"),
                message = obj.optNullableString("message"),
                stack = obj.optNullableString("stack"),
            )
        }
        val exitInfo = root.optObject("exitInfo")?.let { obj ->
            CrashExitInfo(
                reason = obj.requireString("reason"),
                status = obj.requireInt("status"),
                description = obj.optNullableString("description"),
                timestampMillis = obj.requireLong("timestamp"),
                trace = obj.optNullableString("trace"),
            )
        }
        return CrashEnvelope(
            schema = schema,
            crashId = root.requireString("crashId"),
            capturedAtMillis = root.requireLong("capturedAt"),
            source = root.requireEnum("source", CrashSource.entries),
            kind = root.requireEnum("kind", CrashKind.entries),
            app = CrashAppInfo(
                versionName = app.requireString("versionName"),
                versionCode = app.requireLong("versionCode"),
                buildType = app.requireString("buildType"),
                buildId = app.requireString("buildId"),
            ),
            device = CrashDeviceInfo(
                manufacturer = device.requireString("manufacturer"),
                model = device.requireString("model"),
                sdkInt = device.requireInt("sdkInt"),
                abis = device.optJSONArray("abis")?.let { array ->
                    (0 until array.length()).map { index -> array.getString(index) }
                }.orEmpty(),
            ),
            process = CrashProcessInfo(
                name = process.requireString("name"),
                pid = process.requireInt("pid"),
                threadName = process.requireString("threadName"),
                threadId = process.requireLong("threadId"),
                foreground = process.requireBoolean("foreground"),
            ),
            exception = exception,
            exitInfo = exitInfo,
        )
    }

    private fun ensureSize(json: String): String {
        if (json.toByteArray(Charsets.UTF_8).size > CrashStorageKeys.MAX_FILE_BYTES) {
            throw CrashFormatException("crash envelope exceeds max file bytes")
        }
        return json
    }

    private fun StringBuilder.appendJsonOrNull(value: String?) {
        if (value == null) append("null") else appendJson(value)
    }

    private fun StringBuilder.appendJson(raw: String) {
        append('"')
        for (char in raw) {
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char < ' ') {
                    append("\\u").append(char.code.toString(16).padStart(4, '0'))
                } else {
                    append(char)
                }
            }
        }
        append('"')
    }

    private fun org.json.JSONObject.requireObject(key: String): org.json.JSONObject =
        optObject(key) ?: throw CrashFormatException("missing object: $key")

    private fun org.json.JSONObject.optObject(key: String): org.json.JSONObject? =
        if (!has(key) || isNull(key)) null else optJSONObject(key)

    private fun org.json.JSONObject.requireString(key: String): String =
        optNullableString(key) ?: throw CrashFormatException("missing string: $key")

    private fun org.json.JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else getString(key)

    private fun org.json.JSONObject.requireLong(key: String): Long {
        if (!has(key) || isNull(key)) throw CrashFormatException("missing number: $key")
        return getLong(key)
    }

    private fun org.json.JSONObject.requireInt(key: String): Int {
        if (!has(key) || isNull(key)) throw CrashFormatException("missing number: $key")
        return getInt(key)
    }

    private fun org.json.JSONObject.requireBoolean(key: String): Boolean {
        if (!has(key) || isNull(key)) throw CrashFormatException("missing boolean: $key")
        return getBoolean(key)
    }

    private fun <T> org.json.JSONObject.requireEnum(key: String, values: List<T>): T where T : Enum<T> {
        val raw = requireString(key)
        return values.firstOrNull { it.name == raw } ?: throw CrashFormatException("invalid $key: $raw")
    }
}

internal class CrashFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)
