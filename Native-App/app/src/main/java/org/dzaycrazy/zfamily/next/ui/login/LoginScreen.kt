package org.dzaycrazy.zfamily.next.ui.login

import androidx.activity.compose.BackHandler
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dzaycrazy.zfamily.next.R
import org.dzaycrazy.zfamily.next.domain.model.AuthStrings
import org.dzaycrazy.zfamily.next.domain.model.LogoutReason
import org.dzaycrazy.zfamily.next.domain.model.RegisterForm
import org.dzaycrazy.zfamily.next.ui.brand.ZfBackdrop
import org.dzaycrazy.zfamily.next.ui.brand.ZfWordmark

private val Glass = Color(0x0AFFFFFF)
private val Hairline = Color(0x1AFFFFFF)
private val Ink = Color(0xFFF4F5F6)
private val Dim = Color(0xFF9A9AA0)
private val Silver = Color(0xFFD0D0D4)
private val OnSilver = Color(0xFF111113)

// Mọi nút, ô nhập, công tắc dùng hình chữ nhật bo góc (không còn viên thuốc): 16dp cho nút/ô, 18dp cho khung công tắc, 14dp cho nửa công tắc bên trong.
private val ShapeControl = RoundedCornerShape(16.dp)
private val ShapeSwitch = RoundedCornerShape(18.dp)
private val ShapeSwitchItem = RoundedCornerShape(14.dp)
private val ShapeCard = RoundedCornerShape(18.dp)

private const val MODE_MS = 300
private const val DELETE_MS = 14L
private const val TYPE_MS = 24L
private val FieldEnter = fadeIn(tween(220)) + expandVertically(tween(260))
private val FieldExit = fadeOut(tween(140)) + shrinkVertically(tween(220))

/**
 * Đăng nhập, đăng ký và quên mật khẩu cùng một màn: hai nửa đổi giữa đăng nhập/đăng ký, "Quên mật khẩu?" mở chế độ thứ ba.
 * Chữ theo nước của người dùng ([LoginViewModel.lang]). Mật khẩu chỉ giữ trong bộ nhớ, không vào trạng thái lưu của hệ thống.
 */
@Composable
fun LoginScreen(reason: LogoutReason?, vm: LoginViewModel = hiltViewModel()) {
    val st by vm.ui.collectAsStateWithLifecycle()
    val lang by vm.lang.collectAsStateWithLifecycle()
    val t = remember(lang) { AuthStrings.of(lang) }
    var account by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var keep by rememberSaveable { mutableStateOf(true) }
    var showPass by remember { mutableStateOf(false) }
    val register = st.mode == AuthMode.Register
    val forgot = st.mode == AuthMode.Forgot

    BackHandler(enabled = forgot) { vm.setMode(AuthMode.Login) }

    val loginReady = account.isNotBlank() && pass.isNotEmpty()
    val registerReady = RegisterForm.check(account, email, pass, confirm) == null
    val ready = when (st.mode) {
        AuthMode.Login -> loginReady
        AuthMode.Register -> registerReady
        AuthMode.Forgot -> account.isNotBlank() && !st.forgotSent
    }
    val submit = {
        if (!st.busy && ready) {
            when (st.mode) {
                AuthMode.Login -> vm.login(account, pass, keep)
                AuthMode.Register -> vm.register(account, email, pass)
                AuthMode.Forgot -> vm.forgot(account)
            }
        }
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
            TypeText(
                when (st.mode) { AuthMode.Login -> t.welcomeTitle; AuthMode.Register -> t.registerTitle; AuthMode.Forgot -> t.forgotTitle },
                color = Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            TypeText(
                when (st.mode) { AuthMode.Login -> t.welcomeSub; AuthMode.Register -> t.registerSub; AuthMode.Forgot -> t.forgotSub },
                color = Dim, fontSize = 16.sp,
            )
            Spacer(Modifier.height(24.dp))

            AnimatedVisibility(!forgot, enter = FieldEnter, exit = FieldExit) {
                Column {
                    ModeSwitch(t.tabLogin, t.tabRegister, register, enabled = !st.busy) { vm.setMode(it) }
                    Spacer(Modifier.height(20.dp))
                }
            }

            ZfField(
                account, { account = it.take(if (register) RegisterForm.USERNAME_MAX + 4 else 64) },
                placeholder = if (register) t.usernameHint else t.accountHint, icon = R.drawable.ic_user,
                error = if (register && account.isNotEmpty()) RegisterForm.username(account)?.let(t::formError) else null,
                keyboardOptions = KeyboardOptions(
                    imeAction = if (forgot) ImeAction.Done else ImeAction.Next,
                    keyboardType = if (register) KeyboardType.Ascii else KeyboardType.Text,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )
            AnimatedVisibility(register, enter = FieldEnter, exit = FieldExit) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    ZfField(
                        email, { email = it.take(RegisterForm.EMAIL_MAX) },
                        placeholder = t.emailHint, icon = R.drawable.ic_mail,
                        error = if (email.isNotEmpty()) RegisterForm.email(email)?.let(t::formError) else null,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, keyboardType = KeyboardType.Email),
                    )
                }
            }
            AnimatedVisibility(!forgot, enter = FieldEnter, exit = FieldExit) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    PasswordField(
                        t.passwordHint, pass, { pass = it }, showPass, { showPass = !showPass }, t,
                        error = if (register && pass.isNotEmpty()) RegisterForm.password(pass)?.let(t::formError) else null,
                        imeAction = if (register) ImeAction.Next else ImeAction.Done, onDone = submit,
                    )
                }
            }
            AnimatedVisibility(register, enter = FieldEnter, exit = FieldExit) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    PasswordField(
                        t.confirmHint, confirm, { confirm = it }, showPass, { showPass = !showPass }, t,
                        error = if (confirm.isNotEmpty()) RegisterForm.confirm(pass, confirm)?.let(t::formError) else null,
                        imeAction = ImeAction.Done, onDone = submit,
                    )
                }
            }
            AnimatedVisibility(!register && !forgot, enter = FieldEnter, exit = FieldExit) {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    ZfCheck(keep, t.remember, Modifier.weight(1f, fill = false)) { keep = it }
                    Text(
                        t.forgot,
                        Modifier.padding(start = 12.dp).clip(RoundedCornerShape(6.dp)).clickable(enabled = !st.busy, role = Role.Button) { vm.setMode(AuthMode.Forgot) }
                            .padding(vertical = 8.dp, horizontal = 2.dp),
                        color = Ink, fontSize = 14.sp, textDecoration = TextDecoration.Underline,
                    )
                }
            }

            val err = st.error
            val note = when {
                err != null -> t.error(err)
                forgot && st.forgotSent -> t.forgotDone
                !register && !forgot && reason != null -> t.sessionExpired
                register && st.registerOpen == false -> t.registerLocked
                else -> null
            }
            note?.let {
                val isError = err != null || (!register && !forgot && reason != null)
                Text(it, Modifier.padding(top = 12.dp), color = if (isError) MaterialTheme.colorScheme.error else Dim, fontSize = 14.sp)
            }
            Spacer(Modifier.height(20.dp))
            if (!(forgot && st.forgotSent)) {
                SilverButton(
                    text = when {
                        forgot && st.busy -> t.forgotBusy
                        forgot -> t.requestBtn
                        register && st.busy -> t.registerBusy
                        register && st.registerOpen == false -> t.requestBtn
                        register -> t.registerBtn
                        st.busy -> t.loginBusy
                        else -> t.loginBtn
                    },
                    icon = if (register || forgot) R.drawable.ic_plus else R.drawable.ic_login,
                    enabled = !st.busy && ready, onClick = submit,
                )
            }
            if (forgot) {
                Text(
                    t.backToLogin,
                    Modifier.fillMaxWidth().padding(top = 8.dp).clip(ShapeControl).clickable(enabled = !st.busy, role = Role.Button) { vm.setMode(AuthMode.Login) }.padding(vertical = 14.dp),
                    color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(28.dp))
            SafetyCard(t.safetyTitle, t.safetySub)
            Spacer(Modifier.height(16.dp))
            Text(t.copyright, Modifier.fillMaxWidth(), color = Color(0xFF6E6E74), fontSize = 12.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** Bấm xuống thì nút co nhẹ lại (0,97) rồi trả về; không dùng gợn sóng mặc định vì nó tràn ra ngoài góc bo. */
@Composable
private fun Modifier.pressable(enabled: Boolean, role: Role, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.97f else 1f, label = "press")
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)
}

/** Công tắc hai nửa: một nền xám bóng có viền sáng TRƯỢT sang nửa được chọn (không nhảy), chữ và biểu tượng đổi màu theo. */
@Composable
private fun ModeSwitch(login: String, register: String, isRegister: Boolean, enabled: Boolean, onSelect: (AuthMode) -> Unit) {
    val pos by animateFloatAsState(if (isRegister) 1f else 0f, tween(MODE_MS, easing = FastOutSlowInEasing), label = "mode-pos")
    BoxWithConstraints(Modifier.fillMaxWidth().height(56.dp).clip(ShapeSwitch).background(Glass).border(1.dp, Hairline, ShapeSwitch).padding(4.dp)) {
        val half = maxWidth / 2
        Box(
            Modifier.offset { IntOffset((pos * half.roundToPx()).roundToInt(), 0) }.width(half).fillMaxHeight()
                .clip(ShapeSwitchItem).background(Color(0xFF34353A)).border(1.dp, Color(0x33FFFFFF), ShapeSwitchItem),
        )
        Row(Modifier.fillMaxSize()) {
            ModeItem(login, R.drawable.ic_user, !isRegister, enabled, Modifier.weight(1f)) { onSelect(AuthMode.Login) }
            ModeItem(register, R.drawable.ic_plus, isRegister, enabled, Modifier.weight(1f)) { onSelect(AuthMode.Register) }
        }
    }
}

@Composable
private fun ModeItem(text: String, icon: Int, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint by animateColorAsState(if (selected) Ink else Dim, tween(MODE_MS), label = "mode-tint")
    Row(
        modifier.fillMaxHeight().clip(ShapeSwitchItem).pressable(enabled = enabled && !selected, role = Role.Tab, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), tint = tint)
        Spacer(Modifier.width(8.dp))
        Text(text, color = tint, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/**
 * Chữ tự đổi kiểu gõ máy: khi [target] đổi thì xoá lùi từng ký tự tới đoạn đầu chung với chữ mới, rồi gõ tiếp; có dấu nháy trong lúc chạy.
 * Chỗ của chữ mới được giữ sẵn bằng một bản trong suốt nên các ô bên dưới không nhảy lên xuống. Tắt hoạt ảnh hệ thống thì đổi ngay.
 */
@Composable
private fun TypeText(target: String, color: Color, fontSize: TextUnit, fontWeight: FontWeight? = null) {
    val ctx = LocalContext.current
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var shown by remember { mutableStateOf(target) }
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(target) {
        if (still) { shown = target; return@LaunchedEffect }
        typing = true
        while (shown.isNotEmpty() && !target.startsWith(shown)) { shown = shown.dropLast(1); delay(DELETE_MS) }
        while (shown.length < target.length) { shown = target.take(shown.length + 1); delay(TYPE_MS) }
        typing = false
    }
    Box {
        Text(target, color = Color.Transparent, fontSize = fontSize, fontWeight = fontWeight)
        Text(if (typing) "$shown|" else shown, color = color, fontSize = fontSize, fontWeight = fontWeight)
    }
}

/** Ô nhập chữ nhật bo góc, biểu tượng bên trái, gợi ý thay cho nhãn nổi; lỗi hiện ngay dưới ô. */
@Composable
private fun ZfField(
    value: String, onChange: (String) -> Unit, placeholder: String, icon: Int, error: String?,
    keyboardOptions: KeyboardOptions, modifier: Modifier = Modifier,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(), singleLine = true, shape = ShapeControl,
        placeholder = { Text(placeholder, maxLines = 1) },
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
    placeholder: String, value: String, onChange: (String) -> Unit, visible: Boolean, onToggle: () -> Unit, t: AuthStrings,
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
                    contentDescription = if (visible) t.hidePassword else t.showPassword, modifier = Modifier.size(22.dp),
                )
            }
        },
    )
}

/** Hộp chọn bo góc: khung mảnh khi chưa chọn, nền bạc và dấu tích vẽ tay khi chọn. */
@Composable
private fun ZfCheck(checked: Boolean, label: String, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val fill by animateColorAsState(if (checked) Silver else Color.Transparent, label = "check-fill")
    val edge by animateColorAsState(if (checked) Color.Transparent else Color(0x66FFFFFF), label = "check-edge")
    val box = RoundedCornerShape(7.dp)
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 8.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp).clip(box).background(fill).border(1.5.dp, edge, box), contentAlignment = Alignment.Center) {
            if (checked) {
                Canvas(Modifier.size(12.dp)) {
                    val tick = Path().apply {
                        moveTo(size.width * 0.08f, size.height * 0.55f)
                        lineTo(size.width * 0.38f, size.height * 0.85f)
                        lineTo(size.width * 0.94f, size.height * 0.18f)
                    }
                    drawPath(tick, OnSilver, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(label, color = Ink, fontSize = 14.sp)
    }
}

/** Nút chính màu bạc, viền sáng mảnh; chưa đủ dữ liệu hoặc đang gửi thì mờ đi và không bấm được. Chữ và biểu tượng đổi thì mờ chéo. */
@Composable
private fun SilverButton(text: String, icon: Int, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(56.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clip(ShapeControl)
            .background(Brush.verticalGradient(listOf(Color(0xFFEDEEF1), Color(0xFFB4B7BF))))
            .border(1.dp, Color(0x80FFFFFF), ShapeControl)
            .pressable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = text to icon,
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
            label = "button-label",
        ) { (label, ic) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(ic), contentDescription = null, Modifier.size(20.dp), tint = OnSilver)
                Spacer(Modifier.width(8.dp))
                Text(label, color = OnSilver, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SafetyCard(title: String, sub: String) {
    Row(
        Modifier.fillMaxWidth().clip(ShapeCard).background(Glass).border(1.dp, Hairline, ShapeCard).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_shield), contentDescription = null, Modifier.size(28.dp), tint = Silver)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(sub, color = Dim, fontSize = 12.sp)
        }
    }
}
