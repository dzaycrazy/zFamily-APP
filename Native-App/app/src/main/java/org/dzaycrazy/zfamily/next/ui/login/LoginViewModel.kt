package org.dzaycrazy.zfamily.next.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.NetworkError
import org.dzaycrazy.zfamily.next.domain.model.LoginResult
import org.dzaycrazy.zfamily.next.domain.usecase.LoginUseCase
import javax.inject.Inject

data class LoginUi(val busy: Boolean = false, val error: String? = null)

@HiltViewModel
class LoginViewModel @Inject constructor(private val loginUc: LoginUseCase) : ViewModel() {
    private val _ui = MutableStateFlow(LoginUi())
    val ui: StateFlow<LoginUi> = _ui.asStateFlow()

    fun login(account: String, password: String, remember: Boolean) {
        if (_ui.value.busy) return
        _ui.value = LoginUi(busy = true)
        viewModelScope.launch {
            // Thành công: AuthRepository đổi session sang LoggedIn, điều hướng tự chạy theo đó.
            val err = try {
                when (val r = loginUc(account, password, remember)) {
                    is LoginResult.Ok -> null
                    LoginResult.NeedPasskey -> "Tài khoản này đăng nhập bằng vân tay; chưa hỗ trợ trong app"
                    is LoginResult.Fail -> r.message
                }
            } catch (_: NetworkError) {
                "Không kết nối được máy chủ"
            } catch (e: HttpError) {
                e.message
            }
            _ui.update { LoginUi(busy = false, error = err) }
        }
    }
}
