package com.example.fragmject.app.session

import android.content.Context
import coil3.SingletonImageLoader
import com.example.fragmject.core.domain.system.HttpImageCacheCleaner
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** 设置页「清除缓存」使用：不关闭单例，只清空其缓存条目。 */
@Singleton
class AppHttpImageCacheCleaner @Inject constructor(
    private val okHttpClient: OkHttpClient,
    @ApplicationContext private val context: Context,
) : HttpImageCacheCleaner {

    override suspend fun clearCaches() {
        withContext(Dispatchers.IO) {
            okHttpClient.cache?.evictAll()
            val imageLoader = SingletonImageLoader.get(context)
            imageLoader.memoryCache?.clear()
            imageLoader.diskCache?.clear()
        }
    }
}
