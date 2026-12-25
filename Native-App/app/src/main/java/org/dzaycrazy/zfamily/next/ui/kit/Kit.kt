package org.dzaycrazy.zfamily.next.ui.kit

import androidx.compose.ui.graphics.Color
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dzaycrazy.zfamily.next.ui.icons.ZfIcons

/*
 * Bộ thành phần dùng chung cho các màn UI tĩnh (v51.120). Không biết ViewModel, mạng hay Room:
 * màn nào dùng cũng chạy được với dữ liệu mẫu. Phong cách theo Readme: màu phẳng, chữ ngắn, không biểu tượng thừa.
 */

/** Thanh tiêu đề: "Quay lại" (nếu có [onBack]), tên trang, một nút chữ bên phải (nếu có [action]). */
@Composable
fun ZfTopBar(title: String, onBack: (() -> Unit)? = null, action: String? = null, onAction: () -> Unit = {}, actionEnabled: Boolean = true) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) TextButton(onBack) { Text("Quay lại") } else Box(Modifier.size(16.dp))
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (action != null) TextButton(onAction, enabled = actionEnabled) { Text(action) }
        }
        HorizontalDivider(color = Color.Transparent)
    }
}

@Composable
fun ZfSection(title: String) {
    Text(
        title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
fun ZfHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** Hàng có công tắc; [hint] là dòng phụ dưới nhãn. */
@Composable
fun ZfSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, hint: String = "", enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().zfFadeClickable(enabled) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange, enabled = enabled)
    }
}

/** Hàng bấm để mở trang khác; [value] hiện bên phải, dấu "›" báo còn trang con. */
@Composable
fun ZfNavRow(label: String, value: String = "", hint: String = "", onClick: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().zfFadeClickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (value.isNotEmpty()) Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text("›", Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 20.sp)
    }
}

/** Hàng chọn một trong nhiều: mục đang chọn có chữ "Đã chọn" thay vì vòng tròn. */
@Composable
fun ZfChoiceRow(label: String, selected: Boolean, hint: String = "", onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().zfFadeClickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Text("Đã chọn", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun ZfInfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Hàng có nút hành động bên phải (Xoá, Đặt lại, Sao chép...). */
@Composable
fun ZfActionRow(label: String, action: String, hint: String = "", danger: Boolean = false, onClick: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick) { Text(action, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
    }
}

/** Dãy chip cuộn ngang. */
@Composable
fun ZfChips(items: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, s -> FilterChip(selected = i == selected, onClick = { onSelect(i) }, label = { Text(s) }) }
    }
}

/** Avatar chữ cái đầu (không tải ảnh): dùng cho dữ liệu mẫu và chỗ chưa có ảnh. */
@Composable
fun ZfLetter(label: String, size: Dp, modifier: Modifier = Modifier) {
    val initial = label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
    Box(modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
        Text(initial, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = (size.value * 0.42f).sp)
    }
}

/** Khối phẳng nền tô mềm, bo 12dp. */
@Composable
fun ZfCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) { Column(Modifier.padding(14.dp), content = content) }
}

@Composable
fun ZfButton(text: String, onClick: () -> Unit = {}, filled: Boolean = true, modifier: Modifier = Modifier, enabled: Boolean = true) {
    if (filled) Button(onClick, modifier, enabled = enabled, shape = RoundedCornerShape(10.dp)) { Text(text) }
    else FilledTonalButton(onClick, modifier, enabled = enabled, shape = RoundedCornerShape(10.dp)) { Text(text) }
}

/** Khối ảnh giả: ô màu phẳng có nhãn, dùng ở chỗ sau này là ảnh/video thật. */
@Composable
fun ZfMediaBox(label: String, modifier: Modifier = Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.outlineVariant), Alignment.Center) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun ZfEmpty(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun ZfDivider() = HorizontalDivider(color = Color.Transparent)

/** Thanh nút phân đoạn (web: `.sg-seg`) hình viên thuốc: mục đang chọn đảo màu (nền đen chữ trắng). */
@Composable
fun ZfSegmented(items: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        items.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).padding(3.dp).clip(RoundedCornerShape(50))
                    .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onSelect(i) }.padding(vertical = 9.dp),
                Alignment.Center,
            ) {
                Text(
                    label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

/** Dải thông báo ngắn ở đáy màn; [text] rỗng thì không vẽ. Bên gọi tự xoá [text] sau vài giây. */
@Composable
fun ZfNotice(text: String, modifier: Modifier = Modifier) {
    if (text.isEmpty()) return
    Surface(modifier.padding(16.dp), shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.onSurface) {
        Text(text, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.surface, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Hàng của tờ dưới (menu "Thêm", chọn mục): nhãn, dòng phụ tuỳ chọn, [danger] tô màu lỗi. */
@Composable
fun ZfSheetRow(label: String, hint: String = "", danger: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().zfFadeClickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        if (hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** v1.0.0.81: hàng tràn ngang không có hình bo riêng → đè chỉ mờ nội dung, không ripple chữ nhật. */
@Composable
fun Modifier.zfFadeClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fade by animateFloatAsState(if (pressed) 0.55f else 1f, label = "press")
    return graphicsLayer { alpha = fade }.clickable(source, indication = null, enabled = enabled, onClick = onClick)
}

/** v1.0.0.92: nút chỉ có biểu tượng, đè chỉ mờ nhẹ (không gợn sóng tròn hay khối vuông). */
@Composable
fun ZfIconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, box: Dp = 48.dp, iconSize: Dp = 24.dp) {
    Box(modifier.size(box).zfFadeClickable(onClick = onClick), Alignment.Center) {
        Icon(icon, label, Modifier.size(iconSize))
    }
}

/** Ô nhập không viền: nền tô mềm, viền chỉ hiện khi đang gõ. */
@Composable
fun zfFieldColors() = OutlinedTextFieldDefaults.colors(
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    unfocusedBorderColor = Color.Transparent,
    disabledBorderColor = Color.Transparent,
)

/** Nút gửi dùng chung: cùng icon máy bay giấy với web. */
@Composable
fun ZfSendButton(onClick: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick, enabled = enabled) {
        Icon(
            ZfIcons.SendFilled, "Gửi",
            tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
        )
    }
}
