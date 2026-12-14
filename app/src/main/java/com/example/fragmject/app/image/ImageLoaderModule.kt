package com.example.fragmject.app.image

import coil3.ImageLoader
import com.example.fragmject.app.AppImageLoaders
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton

/** 向 feature 层暴露详情图专用 ImageLoader；默认 SingletonImageLoader 仍是列表用的静态 loader。 */
@Module
@InstallIn(SingletonComponent::class)
object ImageLoaderModule {

    @Provides
    @Singleton
    @Named("detail")
    fun provideDetailImageLoader(loaders: AppImageLoaders): ImageLoader = loaders.detail
}
