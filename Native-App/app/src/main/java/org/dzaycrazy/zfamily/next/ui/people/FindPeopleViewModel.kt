package org.dzaycrazy.zfamily.next.ui.people

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.domain.model.FriendAction
import org.dzaycrazy.zfamily.next.domain.model.PeopleText
import org.dzaycrazy.zfamily.next.domain.model.Person
import org.dzaycrazy.zfamily.next.domain.usecase.FriendActionUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.LoadFriendListsUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.LoadSuggestionsUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.SearchPeopleUseCase
import org.dzaycrazy.zfamily.next.ui.settings.userMessageOf
import javax.inject.Inject

data class FindUi(
    val query: String = "",
    val results: List<Person> = emptyList(),
    val searching: Boolean = false,
    /** Lời mời đang chờ mình trả lời. */
    val incoming: List<Person> = emptyList(),
    val suggestions: List<Person> = emptyList(),
    val loading: Boolean = true,
    /** Người đang có việc gửi lên server; khoá nút của riêng người đó. */
    val busy: Set<String> = emptySet(),
    val error: String? = null,
) {
    val searchMode: Boolean get() = query.isNotBlank()
}

@HiltViewModel
class FindPeopleViewModel @Inject constructor(
    private val search: SearchPeopleUseCase,
    private val lists: LoadFriendListsUseCase,
    private val suggest: LoadSuggestionsUseCase,
    private val friend: FriendActionUseCase,
) : ViewModel() {
    private val _ui = MutableStateFlow(FindUi())
    val ui: StateFlow<FindUi> = _ui.asStateFlow()
    private var searchJob: Job? = null

    init { reload() }

    /** Tải lời mời đang chờ và gợi ý kết bạn. */
    fun reload() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            try {
                val (inc, sug) = coroutineScope {
                    val a = async { lists().incoming }
                    val b = async { suggest() }
                    a.await() to b.await()
                }
                _ui.update { it.copy(loading = false, incoming = inc, suggestions = sug) }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, error = userMessageOf(e) ?: "Có lỗi không xác định") }
            }
        }
    }

    /** Gõ tới đâu tìm tới đó, chờ 300 ms sau phím cuối; kết quả trả về trễ của từ khoá cũ bị bỏ. */
    fun setQuery(q: String) {
        _ui.update { it.copy(query = q.take(QUERY_MAX), error = null) }
        searchJob?.cancel()
        val term = q.trim().take(QUERY_MAX)
        if (term.isEmpty()) { _ui.update { it.copy(results = emptyList(), searching = false) }; return }
        searchJob = viewModelScope.launch {
            _ui.update { it.copy(searching = true) }
            delay(DEBOUNCE_MS)
            try {
                val r = search(term)
                if (_ui.value.query.trim() == term) _ui.update { it.copy(results = r, searching = false) }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                _ui.update { it.copy(searching = false, error = userMessageOf(e) ?: "Có lỗi không xác định") }
            }
        }
    }

    fun act(action: FriendAction, p: Person) {
        if (p.user in _ui.value.busy) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = it.busy + p.user, error = null) }
            var err: String? = null
            try { friend(action, p.user) } catch (e: CancellationException) { throw e
            } catch (e: Exception) { err = userMessageOf(e) ?: "Có lỗi không xác định" }
            val rel = PeopleText.after(action)
            _ui.update { s ->
                if (err != null || rel == null) s.copy(busy = s.busy - p.user, error = err)
                else s.copy(
                    busy = s.busy - p.user,
                    results = s.results.map { if (it.user == p.user) it.copy(relation = rel) else it },
                    suggestions = s.suggestions.map { if (it.user == p.user) it.copy(relation = rel) else it },
                    // Trả lời lời mời xong thì người đó rời mục "Lời mời"
                    incoming = if (action == FriendAction.Accept || action == FriendAction.Reject) s.incoming.filter { it.user != p.user } else s.incoming,
                )
            }
            // Lỗi (vd quan hệ đã đổi từ nơi khác): lấy lại dữ liệu thật
            if (err != null) { reload(); if (_ui.value.searchMode) setQuery(_ui.value.query) }
        }
    }

    private companion object {
        const val QUERY_MAX = 40
        const val DEBOUNCE_MS = 300L
    }
}
