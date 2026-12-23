package com.miaowmiaow.feature.collection.ui.myshare

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import com.miaowmiaow.core.domain.state.CollectState
import com.miaowmiaow.core.domain.repository.MyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class MyShareViewModel @Inject constructor(
    repo: MyRepository,
    val collectState: CollectState,
) : ViewModel() {

    val pagingFlow = repo.getMySharePagingData()
        .cachedIn(viewModelScope)

}