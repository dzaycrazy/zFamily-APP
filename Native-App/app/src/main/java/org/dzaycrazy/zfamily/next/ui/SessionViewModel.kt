package org.dzaycrazy.zfamily.next.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.domain.model.SessionState
import org.dzaycrazy.zfamily.next.domain.repo.AuthRepository
import org.dzaycrazy.zfamily.next.domain.usecase.LogoutUseCase
import javax.inject.Inject

@HiltViewModel
class SessionViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val logoutUc: LogoutUseCase,
) : ViewModel() {
    val session: StateFlow<SessionState> = auth.session

    init { if (auth.session.value is SessionState.Unknown) viewModelScope.launch { auth.restore() } }

    fun logout() { viewModelScope.launch { runCatching { logoutUc() } } }
}
