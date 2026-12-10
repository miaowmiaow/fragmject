package com.example.fragmject.core.data.repository.di

import com.example.fragmject.core.data.contract.remote.CacheFillDataSource
import com.example.fragmject.core.data.contract.remote.DownloadRemoteDataSource
import com.example.fragmject.core.data.repository.AuthGatewayImpl
import com.example.fragmject.core.data.repository.AuthStateImpl
import com.example.fragmject.core.data.repository.AuthenticatorLockSettingsImpl
import com.example.fragmject.core.data.repository.AlbumRepositoryImpl
import com.example.fragmject.core.data.repository.system.SystemStorageImpl
import com.example.fragmject.core.data.repository.CoinRankRepositoryImpl
import com.example.fragmject.core.data.repository.CollectStateImpl
import com.example.fragmject.core.data.repository.DownloadRepositoryImpl
import com.example.fragmject.core.data.repository.FontScaleRepositoryImpl
import com.example.fragmject.core.data.repository.FontScaleStateImpl
import com.example.fragmject.core.data.repository.HomeRepositoryImpl
import com.example.fragmject.core.data.repository.MediaRepositoryImpl
import com.example.fragmject.core.data.repository.MyCollectRepositoryImpl
import com.example.fragmject.core.data.repository.MyRepositoryImpl
import com.example.fragmject.core.data.repository.HomeNavRepositoryImpl
import com.example.fragmject.core.data.repository.PetSettingsRepositoryImpl
import com.example.fragmject.core.data.repository.PetSettingsStateImpl
import com.example.fragmject.core.data.repository.PictureEditRepositoryImpl
import com.example.fragmject.core.data.repository.PictureSelectionRepositoryImpl
import com.example.fragmject.core.data.repository.ProjectRepositoryImpl
import com.example.fragmject.core.data.repository.SearchRepositoryImpl
import com.example.fragmject.core.data.repository.SystemRepositoryImpl
import com.example.fragmject.core.data.repository.ThemeStateImpl
import com.example.fragmject.core.data.repository.UserCenterRepositoryImpl
import com.example.fragmject.core.data.repository.UserRepositoryImpl
import com.example.fragmject.core.domain.AuthState
import com.example.fragmject.core.domain.CollectState
import com.example.fragmject.core.domain.auth.AuthGateway
import com.example.fragmject.core.domain.authenticator.AuthenticatorLockSettings
import com.example.fragmject.core.domain.ThemeState
import com.example.fragmject.core.domain.system.SystemStorage
import com.example.fragmject.core.domain.repository.AlbumRepository
import com.example.fragmject.core.domain.repository.CacheFillDownload
import com.example.fragmject.core.domain.repository.CoinRankRepository
import com.example.fragmject.core.domain.repository.DownloadRepository
import com.example.fragmject.core.domain.repository.HomeRepository
import com.example.fragmject.core.domain.repository.MediaRepository
import com.example.fragmject.core.domain.repository.MyCollectRepository
import com.example.fragmject.core.domain.repository.MyRepository
import com.example.fragmject.core.domain.repository.HomeNavRepository
import com.example.fragmject.core.domain.pet.PetSettingsState
import com.example.fragmject.core.domain.repository.PetSettingsRepository
import com.example.fragmject.core.domain.repository.PictureEditRepository
import com.example.fragmject.core.domain.repository.PictureSelectionRepository
import com.example.fragmject.core.domain.repository.ProjectRepository
import com.example.fragmject.core.domain.repository.SearchRepository
import com.example.fragmject.core.domain.repository.SystemRepository
import com.example.fragmject.core.domain.repository.UserCenterRepository
import com.example.fragmject.core.domain.repository.FontScaleRepository
import com.example.fragmject.core.domain.repository.UserRepository
import com.example.fragmject.core.domain.text.FontScaleState
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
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
    abstract fun bindPictureEditRepository(
        impl: PictureEditRepositoryImpl,
    ): PictureEditRepository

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
