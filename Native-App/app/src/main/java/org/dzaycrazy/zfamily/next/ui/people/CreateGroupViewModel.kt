package org.dzaycrazy.zfamily.next.ui.people

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.domain.model.GroupForm
import org.dzaycrazy.zfamily.next.domain.model.PeopleText
import org.dzaycrazy.zfamily.next.domain.model.Person
import org.dzaycrazy.zfamily.next.domain.usecase.CreateGroupUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.LoadFriendListsUseCase
import org.dzaycrazy.zfamily.next.ui.settings.userMessageOf
import javax.inject.Inject

data class GroupUi(
    val loading: Boolean = true,
    val loaded: Boolean = false,
    val friends: List<Person> = emptyList(),
    val name: String = "",
    val filter: String = "",
    /** Giữ thứ tự chọn. */
    val picked: List<String> = emptyList(),
    val creating: Boolean = false,
    val error: String? = null,
) {
    val shown: List<Person> get() = PeopleText.filter(friends, filter)
    val problem: String? get() = GroupForm.check(name, picked.size)
    val canCreate: Boolean get() = loaded && problem == null && !creating
}

@HiltViewModel
class CreateGroupViewModel @Inject constructor(
    private val lists: LoadFriendListsUseCase,
    private val create: CreateGroupUseCase,
) : ViewModel() {
    private val _ui = MutableStateFlow(GroupUi())
    val ui: StateFlow<GroupUi> = _ui.asStateFlow()

    private val _created = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** Id nhóm vừa tạo, để màn hình mở thẳng nhóm. */
    val created: SharedFlow<String> = _created.asSharedFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            try {
                val f = PeopleText.sorted(lists().friends)
                // Bỏ những người đã chọn mà không còn là bạn (đã huỷ kết bạn ở nơi khác)
                _ui.update { s -> s.copy(loading = false, loaded = true, friends = f, picked = s.picked.filter { u -> f.any { it.user == u } }) }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, error = userMessageOf(e) ?: "Có lỗi không xác định") }
            }
        }
    }

    fun setName(v: String) = _ui.update { it.copy(name = v.take(GroupForm.NAME_MAX * 2), error = null) }
    fun setFilter(v: String) = _ui.update { it.copy(filter = v.take(40)) }

    fun toggle(user: String) = _ui.update { s ->
        s.copy(picked = if (user in s.picked) s.picked - user else s.picked + user, error = null)
    }

    fun submit() {
        val s = _ui.value
        if (!s.canCreate) return
        viewModelScope.launch {
            _ui.update { it.copy(creating = true, error = null) }
            try {
                val cid = create(s.name, s.picked)
                _ui.update { it.copy(creating = false) }
                _created.tryEmit(cid)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                _ui.update { it.copy(creating = false, error = userMessageOf(e) ?: "Có lỗi không xác định") }
            }
        }
    }
}
