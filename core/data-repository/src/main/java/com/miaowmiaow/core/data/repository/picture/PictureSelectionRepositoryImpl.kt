package com.miaowmiaow.core.data.repository.picture

import com.miaowmiaow.core.data.contract.settings.KeyValueLocalDataSource
import com.miaowmiaow.core.domain.repository.PictureSelectionRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [PictureSelectionRepository] 的 KV 适配器：整个选中列表存成一条记录。
 *
 * 编码用换行分隔（URI 取自相册，`content://` 不含换行）：比「一个 uri 一条记录」省一次
 * 全表遍历/清理——清空只需覆盖写入空串，而 KV 端口没有删除能力。
 */
@Singleton
class PictureSelectionRepositoryImpl @Inject constructor(
    private val local: KeyValueLocalDataSource,
) : PictureSelectionRepository {

    override suspend fun loadSelectedUris(): List<String> =
        local.observeValue(KEY_SELECTED_URIS)
            .first()
            .lineSequence()
            .filter { it.isNotBlank() }
            .toList()

    override suspend fun saveSelectedUris(uris: List<String>) {
        local.setValue(KEY_SELECTED_URIS, uris.joinToString(SEPARATOR))
    }

    override suspend fun loadPendingCapture(): PictureSelectionRepository.PendingCapture? {
        val encoded = local.observeValue(KEY_PENDING_CAPTURE_URI).first()
        if (encoded.isBlank()) return null
        val separator = encoded.indexOf(SEPARATOR)
        if (separator <= 0) {
            // 兼容尚未发布的纯 URI 格式记录（缺省 createdAt = 0，按陈旧处理）。
            return PictureSelectionRepository.PendingCapture(
                encoded,
                PictureSelectionRepository.CaptureDisposition.AWAITING_RESULT,
            )
        }
        val dispositionName = encoded.substring(0, separator)
        val disposition = PictureSelectionRepository.CaptureDisposition.entries
            .firstOrNull { it.name == dispositionName }
            ?: return null
        val rest = encoded.substring(separator + 1)
        val secondSeparator = rest.indexOf(SEPARATOR)
        // 旧两段格式 disposition\nuri：createdAt 缺省为 0；新三段格式 disposition\ncreatedAt\nuri
        if (secondSeparator > 0) {
            val createdAt = rest.substring(0, secondSeparator).toLongOrNull() ?: 0L
            val uri = rest.substring(secondSeparator + 1).takeIf { it.isNotBlank() } ?: return null
            return PictureSelectionRepository.PendingCapture(uri, disposition, createdAt)
        }
        return PictureSelectionRepository.PendingCapture(rest.takeIf { it.isNotBlank() } ?: return null, disposition)
    }

    override suspend fun savePendingCapture(capture: PictureSelectionRepository.PendingCapture?): Boolean {
        val encoded = capture?.let {
            "${it.disposition.name}$SEPARATOR${it.createdAt}$SEPARATOR${it.uri}"
        }.orEmpty()
        return local.setValue(KEY_PENDING_CAPTURE_URI, encoded)
    }

    private companion object {
        const val KEY_SELECTED_URIS = "picture_selected_uris"
        const val KEY_PENDING_CAPTURE_URI = "picture_pending_capture_uri"
        const val SEPARATOR = "\n"
    }
}
