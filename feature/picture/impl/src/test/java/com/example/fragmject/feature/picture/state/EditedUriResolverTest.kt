package com.example.fragmject.feature.picture.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 编辑后 uri 的进程内解析契约。
 *
 * 当前设计只做进程内映射：同进程返回预览显示编辑图；进程重建后映射消失，
 * 预览回到仍然存在的原图（不会出现坏图）。连续编辑 A→B→C 仍沿链走到 C。
 */
class EditedUriResolverTest {

    @Test
    fun `没有替换记录时原样返回`() {
        val resolver = EditedUriResolver()
        assertEquals(OLD, resolver.resolve(OLD))
    }

    @Test
    fun `本进程记录替换后可解析到新图`() {
        val resolver = EditedUriResolver()
        resolver.remember(OLD, NEW)
        assertEquals(NEW, resolver.resolve(OLD))
    }

    @Test
    fun `同一张图被连续编辑时沿链走到最终 uri`() {
        val resolver = EditedUriResolver()
        resolver.remember(OLD, MID)
        resolver.remember(MID, NEW)
        assertEquals(NEW, resolver.resolve(OLD))
    }

    @Test
    fun `进程重建后映射丢失并回退原图`() {
        // 新实例 = 内存缓存为空，等价于进程重建
        val resolver = EditedUriResolver()
        assertEquals(OLD, resolver.resolve(OLD))
    }

    @Test
    fun `同一 uri 后写入的替换覆盖旧值`() {
        val resolver = EditedUriResolver()
        resolver.remember(OLD, MID)
        resolver.remember(OLD, NEW)
        assertEquals(NEW, resolver.resolve(OLD))
    }

    @Test
    fun `异常成环的数据不会死循环`() {
        val resolver = EditedUriResolver()
        resolver.remember(OLD, NEW)
        resolver.remember(NEW, OLD)

        val resolved = resolver.resolve(OLD)
        assertTrue("应终止并停在环内某个 uri，实际=$resolved", resolved == OLD || resolved == NEW)
    }

    private companion object {
        const val OLD = "content://media/1"
        const val MID = "content://media/2"
        const val NEW = "content://media/3"
    }
}
