package com.miaowmiaow.feature.collection.ui.mycollection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import com.miaowmiaow.core.domain.state.CollectState
import com.miaowmiaow.core.domain.repository.MyCollectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class MyCollectViewModel @Inject constructor(
    repo: MyCollectRepository,
    val collectState: CollectState,
) : ViewModel() {

    val pagingFlow = repo.getMyCollectPagingData()
        .cachedIn(viewModelScope)

}