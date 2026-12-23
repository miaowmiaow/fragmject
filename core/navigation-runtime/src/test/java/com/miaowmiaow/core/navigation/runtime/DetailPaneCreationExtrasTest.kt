package com.miaowmiaow.core.navigation.runtime

import androidx.activity.ComponentActivity
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.MutableCreationExtras
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/**
 * DetailPane 的 CreationExtras 必须能支撑 Hilt 工厂创建 SavedStateHandle（NAV-1）。
 */
@RunWith(RobolectricTestRunner::class)
class DetailPaneCreationExtrasTest {

    @Test
    fun creationExtras_forwardsParentKeysAndOverridesStoreOwner() {
        val parent = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val owner = DetailPaneViewModelStoreOwner(parent)

        val extras = owner.defaultViewModelCreationExtras

        assertSame(parent, extras[SAVED_STATE_REGISTRY_OWNER_KEY])
        assertSame(parent.application, extras[APPLICATION_KEY])
        assertSame(owner, extras[VIEW_MODEL_STORE_OWNER_KEY])
        assertNull(extras[DEFAULT_ARGS_KEY])
    }

    @Test
    fun creationExtras_canCreateSavedStateHandle() {
        val parent = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val owner = DetailPaneViewModelStoreOwner(parent)

        // ViewModelProvider.get 会注入 VIEW_MODEL_KEY，这里手动补上以模拟真实调用
        val extras = MutableCreationExtras(owner.defaultViewModelCreationExtras).apply {
            set(ViewModelProvider.VIEW_MODEL_KEY, "test")
        }

        val handle = extras.createSavedStateHandle()

        assertTrue(handle.keys().isEmpty())
    }

    @Test
    fun creationExtras_withoutParent_stillProvidesStoreOwner() {
        val owner = DetailPaneViewModelStoreOwner(parent = null)

        val extras = owner.defaultViewModelCreationExtras

        assertSame(owner, extras[VIEW_MODEL_STORE_OWNER_KEY])
        assertNull(extras[SAVED_STATE_REGISTRY_OWNER_KEY])
        assertNull(extras[DEFAULT_ARGS_KEY])
    }
}
