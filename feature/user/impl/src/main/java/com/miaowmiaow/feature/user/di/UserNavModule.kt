package com.miaowmiaow.feature.user.di

import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.feature.user.nav.UserNavContentContributor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/**
 * User 导航贡献者的 Hilt multibinding。
 */
@Module
@InstallIn(SingletonComponent::class)
object UserNavModule {

    @Provides
    @IntoSet
    fun provideUserNavContributor(): NavContentContributor = UserNavContentContributor
}
