package com.miaowmiaow.feature.auth.di

import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.feature.auth.nav.AuthNavContentContributor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/**
 * Auth 导航贡献者的 Hilt multibinding。
 */
@Module
@InstallIn(SingletonComponent::class)
object AuthNavModule {

    @Provides
    @IntoSet
    fun provideAuthNavContributor(): NavContentContributor = AuthNavContentContributor
}
