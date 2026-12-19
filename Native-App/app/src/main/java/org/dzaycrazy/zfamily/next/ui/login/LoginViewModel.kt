package org.dzaycrazy.zfamily.next.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.NetworkError
import org.dzaycrazy.zfamily.next.domain.model.AuthText
import org.dzaycrazy.zfamily.next.domain.model.LoginResult
import org.dzaycrazy.zfamily.next.domain.usecase.LoginUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.RegisterUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.RegistrationOpenUseCase
import javax.inject.Inject

enum class AuthMode { Login, Register }

data class LoginUi(
    val mode: AuthMode = AuthMode.Login,
    val busy: Boolean = false,
    val error: String? = null,
    /** null = chưa biết (đang hỏi hoặc không hỏi được); false = đăng ký đang tạm khoá. */
    val registerOpen: Boolean? = null,
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val loginUc: LoginUseCase,
    private val registerUc: RegisterUseCase,
    private val registrationOpen: RegistrationOpenUseCase,
) : ViewModel() {
    private val _ui = MutableStateFlow(LoginUi())
    val ui: StateFlow<LoginUi> = _ui.asStateFlow()

    init { viewModelScope.launch { val open = registrationOpen(); _ui.update { it.copy(registerOpen = open) } } }

    fun setMode(m: AuthMode) { if (!_ui.value.busy) _ui.update { it.copy(mode = m, error = null) } }

    fun login(account: String, password: String, remember: Boolean) = submit { loginUc(account, password, remember) }

    fun register(username: String, email: String, password: String) = submit { registerUc(username, email, password) }

    /** Thành công: AuthRepository đổi session sang LoggedIn, điều hướng tự chạy theo đó. */
    private fun submit(call: suspend () -> LoginResult) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val err = try {
                when (val r = call()) {
                    is LoginResult.Ok -> null
                    LoginResult.NeedPasskey -> "Tài khoản này đăng nhập bằng vân tay; chưa hỗ trợ trong app"
                    is LoginResult.Fail -> AuthText.failure(r.code, r.message)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: NetworkError) {
                "Không kết nối được máy chủ"
            } catch (e: HttpError) {
                AuthText.failure(e.errorCode, e.message)
            }
            _ui.update { it.copy(busy = false, error = err) }
        }
    }
}
