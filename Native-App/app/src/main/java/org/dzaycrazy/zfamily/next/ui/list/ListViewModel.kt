package org.dzaycrazy.zfamily.next.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.SessionState
import org.dzaycrazy.zfamily.next.domain.repo.AuthRepository
import org.dzaycrazy.zfamily.next.domain.usecase.ObserveConnectionUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.ObserveConversationsUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.RefreshConversationsUseCase
import javax.inject.Inject

@HiltViewModel
class ListViewModel @Inject constructor(
    observe: ObserveConversationsUseCase,
    connection: ObserveConnectionUseCase,
    auth: AuthRepository,
    private val refresh: RefreshConversationsUseCase,
) : ViewModel() {
    val convs: StateFlow<List<Conv>> = observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val connected: StateFlow<Boolean> = connection()
    /** Tên của mình, để tìm người kia trong đoạn chat 1-1 (lấy avatar). */
    val me: StateFlow<String> = auth.session.map { (it as? SessionState.LoggedIn)?.me.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    init { viewModelScope.launch { refresh() } }
}
