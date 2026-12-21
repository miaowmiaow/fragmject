package com.example.fragmject.core.testing

import com.example.fragmject.core.domain.CollectState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow

/** 收藏态默认替身：无覆盖、无失败事件、toggle 为空操作；需要断言时可直接读写 `overrides`。 */
class FakeCollectState : CollectState {
    override val overrides: MutableStateFlow<Map<String, Boolean>> = MutableStateFlow(emptyMap())
    override val collectFailed: Flow<String> = emptyFlow()
    override fun toggle(id: String, collect: Boolean) = Unit
}
