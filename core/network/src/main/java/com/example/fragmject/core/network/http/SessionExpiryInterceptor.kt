package com.example.fragmject.core.network.http

import com.example.fragmject.core.data.contract.model.ApiCode
import com.example.fragmject.core.domain.session.SessionExpiryNotifier
import com.google.gson.annotations.SerializedName
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.Interceptor
import okhttp3.Response

/**
 * 识别服务端 -1001（会话失效）。
 *
 * 玩Android 的业务失败仍是 HTTP 200，错误码在 JSON 的 `errorCode` 字段；Retrofit 层
 * 只把它映射成 `DomainResult`，不会触发全局动作。这里在 OkHttp 响应侧 peek 一份
 * 小体（不消费原 body），命中 -1001 时通知导航层清理会话并回登录页。
 *
 * 只检查带身份的路径，避免对公开列表做无意义的 JSON 解析；响应体超过 [MAX_PEEK_BYTES]
 * 时直接跳过——-1001 的错误响应体很小，大响应必然是成功数据。只 peek 1KB，避免积分/收藏
 * 列表等成功响应每次都复制 64KB 再解析。
 */
@Singleton
class SessionExpiryInterceptor @Inject constructor(
    private val notifier: SessionExpiryNotifier,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (!response.isSuccessful || !isPrivateApiPath(request.url.encodedPath)) {
            return response
        }
        val length = response.body.contentLength()
        if (length > MAX_PEEK_BYTES) return response
        val json = try {
            response.peekBody(MAX_PEEK_BYTES).string()
        } catch (_: Exception) {
            return response
        }
        if (containsLoginRequired(json)) {
            notifier.notifyExpired()
        }
        return response
    }

    private companion object {
        const val MAX_PEEK_BYTES = 1024L
    }
}

/** 从 JSON 中读取 errorCode；截断/非 JSON 一律视为未命中。 */
internal fun containsLoginRequired(json: String): Boolean = try {
    GsonUtils.gson.fromJson(json, ErrorCodeProbe::class.java)?.errorCode == ApiCode.LOGIN_REQUIRED
} catch (_: Exception) {
    false
}

private data class ErrorCodeProbe(
    @SerializedName("errorCode") val errorCode: String? = null,
)
