package com.miaowmiaow.feature.diagnostics.di

import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.feature.diagnostics.nav.DiagnosticsNavContentContributor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/**
 * Diagnostics 导航贡献者的 Hilt multibinding。
 */
@Module
@InstallIn(SingletonComponent::class)
object DiagnosticsNavModule {

    @Provides
    @IntoSet
    fun provideDiagnosticsNavContributor(): NavContentContributor = DiagnosticsNavContentContributor
}
