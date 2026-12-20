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
import org.dzaycrazy.zfamily.next.domain.model.AuthError
import org.dzaycrazy.zfamily.next.domain.model.AuthLang
import org.dzaycrazy.zfamily.next.domain.model.LoginResult
import org.dzaycrazy.zfamily.next.domain.repo.AuthLangRepository
import org.dzaycrazy.zfamily.next.domain.usecase.ForgotPasswordUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.LoginUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.RegisterUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.RegistrationOpenUseCase
import javax.inject.Inject

enum class AuthMode { Login, Register, Forgot }

data class LoginUi(
    val mode: AuthMode = AuthMode.Login,
    val busy: Boolean = false,
    val error: AuthError? = null,
    /** null = chưa biết (đang hỏi hoặc không hỏi được); false = đăng ký đang tạm khoá. */
    val registerOpen: Boolean? = null,
    /** Đã gửi yêu cầu quên mật khẩu xong (hiện lời xác nhận thay cho nút gửi). */
    val forgotSent: Boolean = false,
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val loginUc: LoginUseCase,
    private val registerUc: RegisterUseCase,
    private val registrationOpen: RegistrationOpenUseCase,
    private val forgotUc: ForgotPasswordUseCase,
    private val langRepo: AuthLangRepository,
) : ViewModel() {
    private val _ui = MutableStateFlow(LoginUi())
    val ui: StateFlow<LoginUi> = _ui.asStateFlow()

    /** Ngôn ngữ theo nước của người dùng (xem [AuthLangRepository]). */
    val lang: StateFlow<AuthLang> = langRepo.lang

    init {
        viewModelScope.launch { langRepo.refresh() }
        viewModelScope.launch { val open = registrationOpen(); _ui.update { it.copy(registerOpen = open) } }
    }

    fun setMode(m: AuthMode) { if (!_ui.value.busy) _ui.update { it.copy(mode = m, error = null, forgotSent = false) } }

    fun login(account: String, password: String, remember: Boolean) = submit { loginUc(account, password, remember) }

    fun register(username: String, email: String, password: String) = submit { registerUc(username, email, password) }

    fun forgot(account: String) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val err = attempt { forgotUc(account); null }
            _ui.update { it.copy(busy = false, error = err, forgotSent = err == null) }
        }
    }

    /** Thành công: AuthRepository đổi session sang LoggedIn, điều hướng tự chạy theo đó. */
    private fun submit(call: suspend () -> LoginResult) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val err = attempt {
                when (val r = call()) {
                    is LoginResult.Ok -> null
                    LoginResult.NeedPasskey -> AuthError.NeedPasskey
                    is LoginResult.Fail -> AuthError.Server(r.code, r.message)
                }
            }
            _ui.update { it.copy(busy = false, error = err) }
        }
    }

    private suspend fun attempt(call: suspend () -> AuthError?): AuthError? = try {
        call()
    } catch (e: CancellationException) {
        throw e
    } catch (_: NetworkError) {
        AuthError.Network
    } catch (e: HttpError) {
        AuthError.Server(e.errorCode, e.message)
    }
}
