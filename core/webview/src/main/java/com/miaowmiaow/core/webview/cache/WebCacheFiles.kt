package com.miaowmiaow.core.webview.cache

import android.content.Context
import com.miaowmiaow.core.android.platform.cache.CacheDirs
import com.miaowmiaow.core.android.platform.cache.CacheUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

internal data class WebCacheGenerations(
    val anonymous: String = INITIAL,
    val credentialed: String = INITIAL,
    val html: String = INITIAL,
) {
    fun retireCredentialed() = copy(credentialed = UUID.randomUUID().toString())
    fun retireAll() = WebCacheGenerations(
        UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString(),
    )

    companion object {
        private const val INITIAL = "initial"

        fun stored(value: String?): String {
            if (value == null) return INITIAL
            val valid = value == INITIAL || runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)
            return if (valid) value else INITIAL
        }
    }
}

/** 目录名只来自本地代次，不包含 URL 或 Cookie；已退休的目录名不会再次使用。 */
@Singleton
internal class WebCacheFiles internal constructor(
    context: Context,
    private val deleteTree: (File) -> Unit,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context, ::deleteCacheTree)

    private val webRoot by lazy { CacheUtils.getDirFile(context, CacheDirs.WEB) }
    private val privateWebRoot by lazy { File(context.cacheDir, CacheDirs.WEB) }
    private val htmlRoot by lazy { File(context.cacheDir, CacheDirs.WEB_HTML) }
    private val roots by lazy {
        (listOf(webRoot, privateWebRoot, htmlRoot) + listOfNotNull(context.externalCacheDir).flatMap {
            listOf(File(it, CacheDirs.WEB), File(it, CacheDirs.WEB_HTML))
        }).distinct()
    }

    fun anonymous(generations: WebCacheGenerations) = File(webRoot, "anonymous-${generations.anonymous}")
    fun credentialed(generations: WebCacheGenerations) = File(privateWebRoot, "credentialed-${generations.credentialed}")
    fun html(generations: WebCacheGenerations) = File(htmlRoot, "html-${generations.html}")

    fun isCurrent(file: File, generations: WebCacheGenerations) =
        file == anonymous(generations) || file == credentialed(generations) || file == html(generations)

    /** 也清除升级前的扁平目录内容；旧格式（包括 .cred）不会再被读取。 */
    fun sweep(isCurrent: (File) -> Boolean) {
        var failure: IOException? = null
        fun record(cause: Exception) {
            val error = failure ?: IOException("Could not remove retired WebView cache entries").also { failure = it }
            error.addSuppressed(cause)
        }
        for (root in roots) {
            try {
                sweepRoot(root, isCurrent, ::record)
            } catch (e: Exception) {
                record(e)
            }
        }
        failure?.let { throw it }
    }

    private fun sweepRoot(root: File, isCurrent: (File) -> Boolean, record: (Exception) -> Unit) {
        val entries = root.listFiles() ?: if (root.exists()) {
            throw IOException("Could not list ${root.name}")
        } else return
        for (entry in entries) {
            if (isCurrent(entry)) continue
            try {
                deleteTree(entry)
            } catch (e: Exception) {
                record(e)
            }
        }
    }
}

private fun deleteCacheTree(file: File) {
    if (Files.notExists(file.toPath(), NOFOLLOW_LINKS)) return
    Files.walkFileTree(file.toPath(), object : SimpleFileVisitor<Path>() {
        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            Files.deleteIfExists(file)
            return FileVisitResult.CONTINUE
        }

        override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
            if (exc != null) throw exc
            Files.deleteIfExists(dir)
            return FileVisitResult.CONTINUE
        }
    })
}
