package com.miaowmiaow.core.data.repository.di

import com.miaowmiaow.core.data.contract.article.CacheFillDataSource
import com.miaowmiaow.core.data.contract.media.DownloadRemoteDataSource
import com.miaowmiaow.core.data.repository.auth.AuthGatewayImpl
import com.miaowmiaow.core.data.repository.state.AuthStateImpl
import com.miaowmiaow.core.data.repository.otp.AuthenticatorLockSettingsImpl
import com.miaowmiaow.core.data.repository.picture.AlbumRepositoryImpl
import com.miaowmiaow.core.data.repository.system.SystemStorageImpl
import com.miaowmiaow.core.data.repository.user.CoinRankRepositoryImpl
import com.miaowmiaow.core.data.repository.state.CollectStateImpl
import com.miaowmiaow.core.data.repository.media.DownloadRepositoryImpl
import com.miaowmiaow.core.data.repository.settings.FontScaleRepositoryImpl
import com.miaowmiaow.core.data.repository.state.FontScaleStateImpl
import com.miaowmiaow.core.data.repository.home.HomeRepositoryImpl
import com.miaowmiaow.core.data.repository.media.MediaRepositoryImpl
import com.miaowmiaow.core.data.repository.user.MyCollectRepositoryImpl
import com.miaowmiaow.core.data.repository.user.MyRepositoryImpl
import com.miaowmiaow.core.data.repository.home.HomeNavRepositoryImpl
import com.miaowmiaow.core.data.repository.settings.PetSettingsRepositoryImpl
import com.miaowmiaow.core.data.repository.state.PetSettingsStateImpl
import com.miaowmiaow.core.data.repository.picture.PictureSelectionRepositoryImpl
import com.miaowmiaow.core.data.repository.home.ProjectRepositoryImpl
import com.miaowmiaow.core.data.repository.home.SearchRepositoryImpl
import com.miaowmiaow.core.data.repository.home.SystemRepositoryImpl
import com.miaowmiaow.core.data.repository.state.ThemeStateImpl
import com.miaowmiaow.core.data.repository.diagnostics.DiagnosticsRepositoryImpl
import com.miaowmiaow.core.data.repository.user.UserCenterRepositoryImpl
import com.miaowmiaow.core.data.repository.user.UserRepositoryImpl
import com.miaowmiaow.core.domain.state.AuthState
import com.miaowmiaow.core.domain.state.CollectState
import com.miaowmiaow.core.domain.auth.AuthGateway
import com.miaowmiaow.core.domain.authenticator.AuthenticatorLockSettings
import com.miaowmiaow.core.domain.state.ThemeState
import com.miaowmiaow.core.domain.diagnostics.DiagnosticsRepository
import com.miaowmiaow.core.domain.system.SystemStorage
import com.miaowmiaow.core.domain.repository.AlbumRepository
import com.miaowmiaow.core.domain.repository.CacheFillDownload
import com.miaowmiaow.core.domain.repository.CoinRankRepository
import com.miaowmiaow.core.domain.repository.DownloadRepository
import com.miaowmiaow.core.domain.repository.HomeRepository
import com.miaowmiaow.core.domain.repository.MediaRepository
import com.miaowmiaow.core.domain.repository.MyCollectRepository
import com.miaowmiaow.core.domain.repository.MyRepository
import com.miaowmiaow.core.domain.repository.HomeNavRepository
import com.miaowmiaow.core.domain.state.PetSettingsState
import com.miaowmiaow.core.domain.repository.PetSettingsRepository
import com.miaowmiaow.core.domain.repository.PictureSelectionRepository
import com.miaowmiaow.core.domain.repository.ProjectRepository
import com.miaowmiaow.core.domain.repository.SearchRepository
import com.miaowmiaow.core.domain.repository.SystemRepository
import com.miaowmiaow.core.domain.repository.UserCenterRepository
import com.miaowmiaow.core.domain.repository.FontScaleRepository
import com.miaowmiaow.core.domain.repository.UserRepository
import com.miaowmiaow.core.domain.session.SessionCacheCleaner
import com.miaowmiaow.core.domain.state.FontScaleState
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

/**
 * 领域端口 Adapter 绑定。
 *
 * 使用 [Binds] 抽象方法在接口与实现之间建立桥接，替代原先的 [dagger.Provides]
 * 工厂方法，减少 Dagger 生成的 Factory 类数量、加快编译并缩小 dex。
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindUserRepository(impl: UserRepositoryImpl): UserRepository

    @Binds
    @Singleton
    abstract fun bindDiagnosticsRepository(impl: DiagnosticsRepositoryImpl): DiagnosticsRepository

    @Binds
    @Singleton
    abstract fun bindPetSettingsRepository(impl: PetSettingsRepositoryImpl): PetSettingsRepository

    @Binds
    @Singleton
    abstract fun bindPetSettingsState(impl: PetSettingsStateImpl): PetSettingsState

    @Binds
    @Singleton
    abstract fun bindAuthGateway(impl: AuthGatewayImpl): AuthGateway

    @Binds
    @Singleton
    abstract fun bindAuthenticatorLockSettings(
        impl: AuthenticatorLockSettingsImpl,
    ): AuthenticatorLockSettings

    @Binds
    @Singleton
    abstract fun bindMyRepository(impl: MyRepositoryImpl): MyRepository

    @Binds
    @Singleton
    abstract fun bindThemeState(impl: ThemeStateImpl): ThemeState

    @Binds
    @Singleton
    abstract fun bindFontScaleRepository(impl: FontScaleRepositoryImpl): FontScaleRepository

    @Binds
    @Singleton
    abstract fun bindFontScaleState(impl: FontScaleStateImpl): FontScaleState

    @Binds
    @Singleton
    abstract fun bindCollectState(impl: CollectStateImpl): CollectState

    /** 收藏乐观态参与会话清理（登出 / 换号 / 失效时清空）。 */
    @Binds
    @IntoSet
    abstract fun bindCollectStateCleaner(impl: CollectStateImpl): SessionCacheCleaner

    @Binds
    @Singleton
    abstract fun bindAuthState(impl: AuthStateImpl): AuthState

    @Binds
    @Singleton
    abstract fun bindHomeNavRepository(impl: HomeNavRepositoryImpl): HomeNavRepository

    @Binds
    @Singleton
    abstract fun bindHomeRepository(impl: HomeRepositoryImpl): HomeRepository

    @Binds
    @Singleton
    abstract fun bindProjectRepository(impl: ProjectRepositoryImpl): ProjectRepository

    @Binds
    @Singleton
    abstract fun bindCoinRankRepository(impl: CoinRankRepositoryImpl): CoinRankRepository

    @Binds
    @Singleton
    abstract fun bindSystemRepository(impl: SystemRepositoryImpl): SystemRepository

    @Binds
    @Singleton
    abstract fun bindMyCollectRepository(impl: MyCollectRepositoryImpl): MyCollectRepository

    @Binds
    @Singleton
    abstract fun bindSearchRepository(impl: SearchRepositoryImpl): SearchRepository

    @Binds
    @Singleton
    abstract fun bindUserCenterRepository(impl: UserCenterRepositoryImpl): UserCenterRepository

    @Binds
    @Singleton
    abstract fun bindDownloadRepository(impl: DownloadRepositoryImpl): DownloadRepository

    @Binds
    @Singleton
    abstract fun bindMediaRepository(impl: MediaRepositoryImpl): MediaRepository

    @Binds
    @Singleton
    abstract fun bindAlbumRepository(impl: AlbumRepositoryImpl): AlbumRepository

    @Binds
    @Singleton
    abstract fun bindPictureSelectionRepository(
        impl: PictureSelectionRepositoryImpl,
    ): PictureSelectionRepository

    @Binds
    @Singleton
    abstract fun bindSystemStorage(impl: SystemStorageImpl): SystemStorage

    companion object {

        /**
         * 缓存填充专用下载端口。
         *
         * 与通用 [DownloadRepository] 的区别只在底层数据源：这里使用不挂 CookieJar 的
         * [CacheFillDataSource]，避免匿名缓存条目被 OkHttp 自动补上会话 Cookie。
         */
        @Provides
        @Singleton
        @CacheFillDownload
        fun provideCacheFillDownloadRepository(
            @CacheFillDataSource downloader: DownloadRemoteDataSource,
        ): DownloadRepository = DownloadRepositoryImpl(downloader)
    }
}
