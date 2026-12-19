package org.dzaycrazy.zfamily.next.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dzaycrazy.zfamily.next.R
import org.dzaycrazy.zfamily.next.domain.model.RegisterForm
import org.dzaycrazy.zfamily.next.ui.brand.ZfBackdrop
import org.dzaycrazy.zfamily.next.ui.brand.ZfWordmark

private val Glass = Color(0x0AFFFFFF)
private val Hairline = Color(0x1AFFFFFF)
private val Ink = Color(0xFFF4F5F6)
private val Dim = Color(0xFF9A9AA0)
private val OnSilver = Color(0xFF111113)

/** Đăng nhập và đăng ký cùng một màn, đổi bằng công tắc hai nửa ở đầu. Mật khẩu chỉ giữ trong bộ nhớ, không vào trạng thái lưu của hệ thống. */
@Composable
fun LoginScreen(reason: String?, vm: LoginViewModel = hiltViewModel()) {
    val st by vm.ui.collectAsStateWithLifecycle()
    var account by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var keep by rememberSaveable { mutableStateOf(true) }
    var showPass by remember { mutableStateOf(false) }
    val register = st.mode == AuthMode.Register

    val loginReady = account.isNotBlank() && pass.isNotEmpty()
    val registerReady = RegisterForm.check(account, email, pass, confirm) == null
    val ready = if (register) registerReady else loginReady
    val submit = {
        if (!st.busy && ready) { if (register) vm.register(account, email, pass) else vm.login(account, pass, keep) }
    }

    Box(Modifier.fillMaxSize()) {
        ZfBackdrop()
        Image(
            painterResource(R.drawable.logo_z), contentDescription = null, alpha = 0.07f,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = 96.dp, y = 56.dp).size(280.dp),
        )
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(36.dp))
            Image(painterResource(R.drawable.logo_z), contentDescription = "zFamily", modifier = Modifier.size(52.dp))
            Spacer(Modifier.height(6.dp))
            ZfWordmark(22.sp)
            Spacer(Modifier.height(40.dp))
            Text(if (register) "Create account" else "Welcome back!", color = Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(if (register) "Sign up to join zFamily" else "Sign in to continue to zFamily", color = Dim, fontSize = 16.sp)
            Spacer(Modifier.height(24.dp))

            ModeSwitch(register, enabled = !st.busy) { vm.setMode(it) }
            Spacer(Modifier.height(20.dp))

            ZfField(
                account, { account = it.take(if (register) RegisterForm.USERNAME_MAX + 4 else 64) },
                placeholder = if (register) "Tên người dùng" else "Email hoặc tài khoản", icon = R.drawable.ic_user,
                error = if (register && account.isNotEmpty()) RegisterForm.username(account) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, keyboardType = if (register) KeyboardType.Ascii else KeyboardType.Text),
            )
            if (register) {
                Spacer(Modifier.height(10.dp))
                ZfField(
                    email, { email = it.take(RegisterForm.EMAIL_MAX) },
                    placeholder = "Email", icon = R.drawable.ic_mail,
                    error = if (email.isNotEmpty()) RegisterForm.email(email) else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, keyboardType = KeyboardType.Email),
                )
            }
            Spacer(Modifier.height(10.dp))
            PasswordField(
                "Mật khẩu", pass, { pass = it }, showPass, { showPass = !showPass },
                error = if (register && pass.isNotEmpty()) RegisterForm.password(pass) else null,
                imeAction = if (register) ImeAction.Next else ImeAction.Done, onDone = submit,
            )
            if (register) {
                Spacer(Modifier.height(10.dp))
                PasswordField(
                    "Nhập lại mật khẩu", confirm, { confirm = it }, showPass, { showPass = !showPass },
                    error = if (confirm.isNotEmpty()) RegisterForm.confirm(pass, confirm) else null,
                    imeAction = ImeAction.Done, onDone = submit,
                )
            } else {
                Row(Modifier.fillMaxWidth().clickable { keep = !keep }.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        keep, { keep = it },
                        colors = CheckboxDefaults.colors(checkedColor = Color(0xFFD0D0D4), checkmarkColor = OnSilver, uncheckedColor = Color(0x80FFFFFF)),
                    )
                    Text("Ghi nhớ đăng nhập", color = Ink, fontSize = 14.sp)
                }
            }

            val note = when {
                st.error != null -> st.error
                !register && reason != null -> reason
                register && st.registerOpen == false -> "Đăng ký đang tạm khoá"
                else -> null
            }
            note?.let {
                val isError = st.error != null || (!register && reason != null)
                Text(it, Modifier.padding(top = 12.dp), color = if (isError) MaterialTheme.colorScheme.error else Dim, fontSize = 14.sp)
            }
            Spacer(Modifier.height(20.dp))
            SilverButton(
                text = when {
                    register && st.busy -> "Đang tạo tài khoản"
                    register && st.registerOpen == false -> "Gửi yêu cầu"
                    register -> "Tạo tài khoản"
                    st.busy -> "Đang đăng nhập"
                    else -> "Đăng nhập"
                },
                icon = if (register) R.drawable.ic_plus else R.drawable.ic_login,
                enabled = !st.busy && ready, onClick = submit,
            )
            Spacer(Modifier.height(28.dp))
            SafetyCard()
            Spacer(Modifier.height(16.dp))
            Text("© 2026 zFamily. All rights reserved.", Modifier.fillMaxWidth(), color = Color(0xFF6E6E74), fontSize = 12.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** Công tắc hai nửa dạng viên thuốc; nửa đang chọn có nền xám bóng và viền sáng, nửa kia trong suốt. */
@Composable
private fun ModeSwitch(register: Boolean, enabled: Boolean, onSelect: (AuthMode) -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp).clip(CircleShape).background(Glass).border(1.dp, Hairline, CircleShape).padding(4.dp)) {
        ModeItem("Đăng nhập", R.drawable.ic_user, !register, enabled, Modifier.weight(1f)) { onSelect(AuthMode.Login) }
        ModeItem("Đăng ký", R.drawable.ic_plus, register, enabled, Modifier.weight(1f)) { onSelect(AuthMode.Register) }
    }
}

@Composable
private fun ModeItem(text: String, icon: Int, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val base = modifier.fillMaxHeight().clip(CircleShape)
    val look = if (selected) {
        base.background(Brush.verticalGradient(listOf(Color(0xFF4B4C52), Color(0xFF26272B)))).border(1.dp, Color(0x33FFFFFF), CircleShape)
    } else base
    Row(
        look.clickable(enabled = enabled && !selected, role = Role.Tab, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), tint = if (selected) Ink else Dim)
        Spacer(Modifier.width(8.dp))
        Text(text, color = if (selected) Ink else Dim, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** Ô nhập dạng viên thuốc, biểu tượng bên trái, gợi ý thay cho nhãn nổi; lỗi hiện ngay dưới ô. */
@Composable
private fun ZfField(
    value: String, onChange: (String) -> Unit, placeholder: String, icon: Int, error: String?,
    keyboardOptions: KeyboardOptions, modifier: Modifier = Modifier,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(), singleLine = true, shape = CircleShape,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp)) },
        trailingIcon = trailing,
        isError = error != null,
        supportingText = if (error != null) ({ Text(error) }) else null,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Glass, unfocusedContainerColor = Glass, errorContainerColor = Glass,
            focusedBorderColor = Color(0x66FFFFFF), unfocusedBorderColor = Hairline, errorBorderColor = MaterialTheme.colorScheme.error,
            focusedPlaceholderColor = Dim, unfocusedPlaceholderColor = Dim,
            focusedLeadingIconColor = Ink, unfocusedLeadingIconColor = Dim, errorLeadingIconColor = MaterialTheme.colorScheme.error,
            focusedTrailingIconColor = Ink, unfocusedTrailingIconColor = Dim,
            cursorColor = Ink,
        ),
    )
}

@Composable
private fun PasswordField(
    placeholder: String, value: String, onChange: (String) -> Unit, visible: Boolean, onToggle: () -> Unit,
    error: String?, imeAction: ImeAction, onDone: () -> Unit,
) {
    ZfField(
        value, onChange, placeholder, R.drawable.ic_lock, error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailing = {
            IconButton(onToggle) {
                Icon(
                    painterResource(if (visible) R.drawable.ic_eye_off else R.drawable.ic_eye),
                    contentDescription = if (visible) "Ẩn mật khẩu" else "Hiện mật khẩu", Modifier.size(22.dp),
                )
            }
        },
    )
}

/** Nút chính màu bạc; chưa đủ dữ liệu hoặc đang gửi thì mờ đi và không bấm được. */
@Composable
private fun SilverButton(text: String, icon: Int, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f }.clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color(0xFFEDEEF1), Color(0xFFB4B7BF))))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), tint = OnSilver)
        Spacer(Modifier.width(8.dp))
        Text(text, color = OnSilver, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SafetyCard() {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Glass).border(1.dp, Hairline, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_shield), contentDescription = null, Modifier.size(28.dp), tint = Color(0xFFD0D0D4))
        Spacer(Modifier.width(14.dp))
        Column {
            Text("An toàn • Bảo mật • Riêng tư", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text("zFamily luôn đặt sự an toàn của bạn lên hàng đầu.", color = Dim, fontSize = 12.sp)
        }
    }
}
