package com.miaowmiaow.feature.calendar.di

import com.miaowmiaow.core.navigation.runtime.NavContentContributor
import com.miaowmiaow.feature.calendar.nav.CalendarNavContentContributor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/**
 * Calendar 导航贡献者的 Hilt multibinding。
 */
@Module
@InstallIn(SingletonComponent::class)
object CalendarNavModule {

    @Provides
    @IntoSet
    fun provideCalendarNavContributor(): NavContentContributor = CalendarNavContentContributor
}
