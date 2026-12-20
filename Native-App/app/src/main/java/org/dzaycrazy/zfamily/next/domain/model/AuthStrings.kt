package org.dzaycrazy.zfamily.next.domain.model

/**
 * Ngôn ngữ của màn mở app, đăng nhập, đăng ký, quên mật khẩu (các màn còn lại của app vẫn tiếng Việt).
 * Chọn theo QUỐC GIA của người dùng, cùng bảng nước → ngôn ngữ với trang web (src/Server/System/geo-lang.js); chỉ có những ngôn ngữ server có file trong src/Languages.
 */
enum class AuthLang(val code: String) {
    Vi("vi"), En("en"), Ja("ja");

    companion object {
        /** "vi", "vi-VN", "ja_JP" → ngôn ngữ tương ứng; mã lạ hoặc rỗng → null. */
        fun fromCode(code: String?): AuthLang? {
            val main = code.orEmpty().trim().substringBefore('-').substringBefore('_').lowercase()
            return entries.firstOrNull { it.code == main }
        }

        /** Server biết nước thì tin server (nước chưa có bản dịch → English, như trang web); không biết nước → null để dùng ngôn ngữ máy. */
        fun fromServer(cc: String?, lang: String?): AuthLang? = if (cc.isNullOrBlank()) null else fromCode(lang) ?: En

        fun fromDevice(tag: String?): AuthLang = fromCode(tag) ?: En
    }
}

/** Toàn bộ chữ của các màn trên, theo ngôn ngữ. Thêm trường thì phải điền đủ cả ba bản (AuthStringsTest kiểm không trống). */
class AuthStrings(
    val welcomeTitle: String, val welcomeSub: String, val registerTitle: String, val registerSub: String,
    val tabLogin: String, val tabRegister: String,
    val accountHint: String, val usernameHint: String, val emailHint: String, val passwordHint: String, val confirmHint: String,
    val showPassword: String, val hidePassword: String,
    val remember: String, val forgot: String,
    val loginBtn: String, val loginBusy: String, val registerBtn: String, val registerBusy: String, val requestBtn: String,
    val registerLocked: String, val registerLockedSent: String,
    val safetyTitle: String, val safetySub: String, val copyright: String,
    val forgotTitle: String, val forgotSub: String, val forgotBusy: String, val forgotDone: String, val backToLogin: String,
    val sessionExpired: String, val networkError: String, val needPasskey: String, val captcha: String,
    val badCredentials: String, val rateLimited: String, val serverBusy: String, val missingFields: String,
    val usernameTaken: String, val emailTaken: String, val usernameReserved: String, val pwWeak: String,
    val errUsername: String, val errEmail: String, val errPwShort: String, val errPwUpper: String,
    val errPwDigit: String, val errPwSpecial: String, val errConfirm: String,
) {
    fun formError(e: FormErr): String = when (e) {
        FormErr.Username -> errUsername
        FormErr.Email -> errEmail
        FormErr.PwShort -> errPwShort
        FormErr.PwUpper -> errPwUpper
        FormErr.PwDigit -> errPwDigit
        FormErr.PwSpecial -> errPwSpecial
        FormErr.Confirm -> errConfirm
    }

    /**
     * Lời nhắn khi đăng nhập/đăng ký/quên mật khẩu thất bại. Mã server đã biết thì dùng bản dịch của app; mã lạ thì để nguyên lời của server.
     * Khi server bật xác minh robot (Turnstile) app không vượt được bước đó (không dùng WebView), nên nói thẳng thay vì bảo tick ô xác minh.
     */
    fun error(e: AuthError): String = when (e) {
        AuthError.Network -> networkError
        AuthError.NeedPasskey -> needPasskey
        is AuthError.Server -> failure(e.code, e.message)
    }

    fun failure(code: String?, message: String): String = when (code) {
        "captchaRequired", "captchaFailed" -> captcha
        "badCredentials" -> badCredentials
        "rateLimited" -> rateLimited
        "temporarilyUnavailable", "serverError" -> serverBusy
        "missingFields" -> missingFields
        "usernameInvalid" -> errUsername
        "emailInvalid" -> errEmail
        "pwTooShort" -> errPwShort
        "pwWeak" -> pwWeak
        "usernameTaken" -> usernameTaken
        "emailTaken" -> emailTaken
        "usernameReserved" -> usernameReserved
        "registerLocked" -> registerLockedSent
        else -> message
    }

    companion object {
        fun of(lang: AuthLang): AuthStrings = when (lang) {
            AuthLang.Vi -> VI
            AuthLang.En -> EN
            AuthLang.Ja -> JA
        }

        private val VI = AuthStrings(
            welcomeTitle = "Chào mừng trở lại!", welcomeSub = "Đăng nhập để tiếp tục với zFamily",
            registerTitle = "Tạo tài khoản", registerSub = "Đăng ký để tham gia zFamily",
            tabLogin = "Đăng nhập", tabRegister = "Đăng ký",
            accountHint = "Email hoặc tài khoản", usernameHint = "Tên người dùng", emailHint = "Email",
            passwordHint = "Mật khẩu", confirmHint = "Nhập lại mật khẩu",
            showPassword = "Hiện mật khẩu", hidePassword = "Ẩn mật khẩu",
            remember = "Ghi nhớ đăng nhập", forgot = "Quên mật khẩu?",
            loginBtn = "Đăng nhập", loginBusy = "Đang đăng nhập", registerBtn = "Tạo tài khoản", registerBusy = "Đang tạo tài khoản", requestBtn = "Gửi yêu cầu",
            registerLocked = "Đăng ký đang tạm khoá", registerLockedSent = "Đăng ký đang tạm khoá. Yêu cầu của bạn đã được ghi nhận.",
            safetyTitle = "An toàn • Bảo mật • Riêng tư", safetySub = "zFamily luôn đặt sự an toàn của bạn lên hàng đầu.",
            copyright = "© 2026 zFamily. Bảo lưu mọi quyền.",
            forgotTitle = "Quên mật khẩu?", forgotSub = "Quản trị viên sẽ hỗ trợ đặt lại mật khẩu cho bạn",
            forgotBusy = "Đang gửi", forgotDone = "Đã ghi nhận yêu cầu. Quản trị viên sẽ liên hệ qua email đã đăng ký.", backToLogin = "Quay lại đăng nhập",
            sessionExpired = "Phiên đã hết hạn", networkError = "Không kết nối được máy chủ",
            needPasskey = "Tài khoản này đăng nhập bằng vân tay; chưa hỗ trợ trong app",
            captcha = "Máy chủ đang bật xác minh robot; app chưa hỗ trợ bước này",
            badCredentials = "Tài khoản hoặc mật khẩu không đúng", rateLimited = "Thử quá nhiều lần, vui lòng đợi một lúc rồi thử lại",
            serverBusy = "Máy chủ đang bận, thử lại sau", missingFields = "Vui lòng nhập đầy đủ thông tin",
            usernameTaken = "Tên người dùng đã có người dùng", emailTaken = "Email này đã được đăng ký", usernameReserved = "Tên người dùng này được dành riêng",
            pwWeak = "Mật khẩu cần 1 chữ in hoa, 1 chữ số và 1 ký tự đặc biệt",
            errUsername = "Tên người dùng 3-20 ký tự: chữ, số, dấu gạch dưới hoặc chấm", errEmail = "Email không hợp lệ",
            errPwShort = "Mật khẩu tối thiểu ${RegisterForm.PASSWORD_MIN} ký tự", errPwUpper = "Mật khẩu cần 1 chữ in hoa",
            errPwDigit = "Mật khẩu cần 1 chữ số", errPwSpecial = "Mật khẩu cần 1 ký tự đặc biệt", errConfirm = "Mật khẩu nhập lại không khớp",
        )

        private val EN = AuthStrings(
            welcomeTitle = "Welcome back!", welcomeSub = "Sign in to continue to zFamily",
            registerTitle = "Create account", registerSub = "Sign up to join zFamily",
            tabLogin = "Sign in", tabRegister = "Sign up",
            accountHint = "Email or username", usernameHint = "Username", emailHint = "Email",
            passwordHint = "Password", confirmHint = "Confirm password",
            showPassword = "Show password", hidePassword = "Hide password",
            remember = "Remember me", forgot = "Forgot password?",
            loginBtn = "Sign in", loginBusy = "Signing in", registerBtn = "Create account", registerBusy = "Creating account", requestBtn = "Send request",
            registerLocked = "Sign-up is temporarily closed", registerLockedSent = "Sign-up is temporarily closed. Your request has been recorded.",
            safetyTitle = "Safe • Secure • Private", safetySub = "zFamily always puts your safety first.",
            copyright = "© 2026 zFamily. All rights reserved.",
            forgotTitle = "Forgot password?", forgotSub = "An administrator will help reset your password",
            forgotBusy = "Sending", forgotDone = "Request received. An administrator will contact you at your registered email.", backToLogin = "Back to sign in",
            sessionExpired = "Session expired", networkError = "Can't reach the server",
            needPasskey = "This account signs in with a passkey, which the app doesn't support yet",
            captcha = "The server requires robot verification, which the app doesn't support yet",
            badCredentials = "Wrong account or password", rateLimited = "Too many attempts, please wait a while and try again",
            serverBusy = "The server is busy, try again later", missingFields = "Please fill in all fields",
            usernameTaken = "Username is already taken", emailTaken = "This email is already registered", usernameReserved = "This username is reserved",
            pwWeak = "Password needs 1 uppercase letter, 1 digit and 1 special character",
            errUsername = "Username must be 3-20 characters: letters, numbers, underscore or dot", errEmail = "Invalid email",
            errPwShort = "Password needs at least ${RegisterForm.PASSWORD_MIN} characters", errPwUpper = "Password needs 1 uppercase letter",
            errPwDigit = "Password needs 1 digit", errPwSpecial = "Password needs 1 special character", errConfirm = "Passwords don't match",
        )

        private val JA = AuthStrings(
            welcomeTitle = "おかえりなさい！", welcomeSub = "zFamilyにログインして続ける",
            registerTitle = "アカウント作成", registerSub = "zFamilyに登録して参加",
            tabLogin = "ログイン", tabRegister = "新規登録",
            accountHint = "メールアドレスまたはアカウント", usernameHint = "ユーザー名", emailHint = "メールアドレス",
            passwordHint = "パスワード", confirmHint = "パスワード（再入力）",
            showPassword = "パスワードを表示", hidePassword = "パスワードを隠す",
            remember = "ログイン状態を保存", forgot = "パスワードをお忘れですか？",
            loginBtn = "ログイン", loginBusy = "ログイン中", registerBtn = "アカウント作成", registerBusy = "作成中", requestBtn = "リクエストを送信",
            registerLocked = "新規登録は一時停止中です", registerLockedSent = "新規登録は一時停止中です。リクエストを記録しました。",
            safetyTitle = "安全 • セキュア • プライバシー", safetySub = "zFamilyは常にあなたの安全を最優先に考えます。",
            copyright = "© 2026 zFamily. All rights reserved.",
            forgotTitle = "パスワードをお忘れですか？", forgotSub = "管理者がパスワードの再設定をお手伝いします",
            forgotBusy = "送信中", forgotDone = "リクエストを受け付けました。管理者が登録済みのメールアドレスに連絡します。", backToLogin = "ログインに戻る",
            sessionExpired = "セッションの有効期限が切れました", networkError = "サーバーに接続できません",
            needPasskey = "このアカウントはパスキーでログインします。アプリはまだ対応していません",
            captcha = "サーバーでロボット認証が有効です。アプリはまだ対応していません",
            badCredentials = "アカウントまたはパスワードが正しくありません", rateLimited = "試行回数が多すぎます。しばらくしてからもう一度お試しください",
            serverBusy = "サーバーが混み合っています。後でもう一度お試しください", missingFields = "すべての項目を入力してください",
            usernameTaken = "このユーザー名は既に使われています", emailTaken = "このメールアドレスは既に登録されています", usernameReserved = "このユーザー名は予約されています",
            pwWeak = "パスワードには大文字・数字・記号が各1文字必要です",
            errUsername = "ユーザー名は3〜20文字（英数字、アンダースコア、ピリオド）", errEmail = "メールアドレスが正しくありません",
            errPwShort = "パスワードは${RegisterForm.PASSWORD_MIN}文字以上必要です", errPwUpper = "パスワードに大文字が1文字必要です",
            errPwDigit = "パスワードに数字が1文字必要です", errPwSpecial = "パスワードに記号が1文字必要です", errConfirm = "パスワードが一致しません",
        )
    }
}
