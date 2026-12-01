package com.example.fragmject.core.data.contract.remote

import javax.inject.Qualifier

/**
 * 缓存填充专用 [DownloadRemoteDataSource]。
 *
 * 与通用下载数据源的区别：实现不得使用会自动补 Cookie 的 client，
 * 否则「匿名」缓存条目会实际携带会话身份。
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CacheFillDataSource
