package com.example.fragmject.feature.picture.state

import javax.inject.Inject
import javax.inject.Singleton

/**
 * 「旧图 uri → 编辑后新图 uri」的进程内解析器。
 *
 * 编辑保存后原图保留，因此不再需要持久化替换关系：
 * - 同进程内返回预览：内存映射让用户立即看到编辑图；
 * - 进程重建/返回栈恢复：映射随进程丢失，预览显示仍然存在的原图，不会出现坏图；
 * - 其他页面重新打开原图：也显示原图，不会被历史编辑全局覆盖。
 *
 * 本类只负责沿链解析（兼容同一张图被连续编辑多次，A→B→C）。
 * [MAX_HOPS] 仅用于防御异常数据形成的环。
 */
@Singleton
class EditedUriResolver @Inject constructor() {

    /** 本进程内产生的替换关系；进程重建后为空。 */
    private val replacements = HashMap<String, String>()

    /** 记录本次进程内刚产生的替换。 */
    fun remember(oldUri: String, newUri: String) {
        replacements[oldUri] = newUri
    }

    /** 解析出 [rawUri] 最终应展示的 uri；没有替换记录时原样返回。 */
    fun resolve(rawUri: String): String {
        var current = rawUri
        repeat(MAX_HOPS) {
            val next = replacements[current] ?: return current
            if (next == current) return current
            current = next
        }
        return current
    }

    private companion object {
        const val MAX_HOPS = 8
    }
}
