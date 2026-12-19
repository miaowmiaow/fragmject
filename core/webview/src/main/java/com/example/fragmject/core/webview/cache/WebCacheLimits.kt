package com.example.fragmject.core.webview.cache

/**
 * 缓存容量、过期与并发上限。
 *
 * 从 `WebResourceCacheManager` 抽出：这些数值是策略边界，集中维护便于审阅与回归；
 * 实际判定逻辑见 [WebCachePolicy]，清理实现见 [WebCacheEviction]。
 */

/**
 * mtime 回写的最小间隔。
 *
 * 命中时会 touch mtime 作为 LRU 依据，而 touch 是一次
 * utimes 写系统调用，发生在 `shouldInterceptRequest` 的同步路径上。
 * LRU 只需要「大致最近使用」的粒度，因此限制回写频率。
 */
internal const val MTIME_TOUCH_INTERVAL_MS = 60_000L

/** 并发缓存填充上限：避免首屏几十个资源同时下载抢占带宽与线程。 */
internal const val MAX_CONCURRENT_DOWNLOADS = 4

/** 本地缓存文件数上限。超过时按 mtime 淘汰最旧文件，mtime 在每次命中时被 touch。 */
internal const val WEB_CACHE_MAX_FILES = 5000

/** 静态资源缓存总字节上限：文件数限额挡不住「少而大」的资源。 */
internal const val WEB_CACHE_MAX_BYTES = 100L * 1024 * 1024

/** HTML 缓存文件数上限（不含 `.meta` 旁注文件），超过时按 mtime 淘汰最旧文件。 */
internal const val HTML_CACHE_MAX_FILES = 200

/** HTML 缓存总字节上限。 */
internal const val HTML_CACHE_MAX_BYTES = 20L * 1024 * 1024

/** HTML 硬过期时长：超过则强制回源，避免后台刷新持续失败导致内容永久陈旧。 */
internal const val HTML_HARD_EXPIRE_MS = 7L * 24 * 60 * 60 * 1000

/**
 * HTML 最小刷新间隔：命中缓存且距上次**成功刷新**不足该间隔时，直接返回缓存，
 * 不再发起后台刷新。
 *
 * mtime 在命中时不会被 touch、只在下载成功时写入（见 `WebResourceCacheManager.scheduleHtmlDownload`），
 * 因此 mtime 即「上次成功刷新时间」，可直接用作间隔判断。
 * 没有这层判断时，1 分钟内重复打开同一文章会触发 N 次完整 HTML 下载。
 */
internal const val HTML_MIN_REFRESH_INTERVAL_MS = 5L * 60 * 1000

/** HTML 下载中的临时文件后缀（静态资源的临时文件由 [WebResourceFetcher] 管理）。 */
internal const val HTML_TMP_SUFFIX = ".tmp"

internal const val DEFAULT_HTML_MIME = "text/html"
