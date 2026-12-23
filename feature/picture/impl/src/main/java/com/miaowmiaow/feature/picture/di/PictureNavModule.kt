package com.miaowmiaow.feature.picture.di

import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.feature.picture.nav.PictureNavContentContributor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/**
 * Picture 导航贡献者的 Hilt multibinding。
 */
@Module
@InstallIn(SingletonComponent::class)
object PictureNavModule {

    @Provides
    @IntoSet
    fun providePictureNavContributor(): NavContentContributor = PictureNavContentContributor
}
