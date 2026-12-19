package com.example.fragmject.core.webview.settings

import android.content.Context
import com.example.fragmject.core.domain.system.WebLinkOpenSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.core.content.edit

/**
 * 网页链接打开方式：默认新开页，保持改造前行为。
 *
 * 用 SharedPreferences 持久化，进程重建后仍生效；内存 StateFlow 供 Compose 实时观察。
 */
@Singleton
class SharedPreferencesWebLinkOpenSettings @Inject constructor(
    @ApplicationContext context: Context,
) : WebLinkOpenSettings {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _openInNewPage = MutableStateFlow(prefs.getBoolean(KEY_OPEN_IN_NEW_PAGE, true))

    override val openInNewPage: StateFlow<Boolean> = _openInNewPage.asStateFlow()

    override fun setOpenInNewPage(value: Boolean) {
        prefs.edit { putBoolean(KEY_OPEN_IN_NEW_PAGE, value) }
        _openInNewPage.value = value
    }

    private companion object {
        const val PREFS_NAME = "web_link_settings"
        const val KEY_OPEN_IN_NEW_PAGE = "open_in_new_page"
    }
}
