package org.dzaycrazy.zfamily.next.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dzaycrazy.zfamily.next.ui.theme.ZfRed

/*
 * Hình khối của giao diện kiểu web (v51.152 trở đi, theo ảnh tham chiếu v51.140): avatar ô vuông bo góc, avatar nhóm hai ô chồng,
 * nút viên thuốc, huy hiệu đỏ.
 */

/** Avatar chữ cái đầu hình ô vuông bo góc (1/4 cạnh), như avatar của web từ v51.127. [dark] = nền tối chữ trắng (avatar nhóm). */
@Composable
fun ZfSquare(label: String, size: Dp, modifier: Modifier = Modifier, dark: Boolean = false) {
    val initial = label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.25f))
            .background(if (dark) Color(0xFF2B2B2D) else MaterialTheme.colorScheme.outlineVariant),
        Alignment.Center,
    ) {
        Text(initial, color = if (dark) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = (size.value * 0.42f).sp)
    }
}

/** Avatar nhóm: hai ô vuông tối xếp chéo, ô trước có viền cùng màu nền thẻ (web v51.136). */
@Composable
fun ZfGroupAvatar(first: String, second: String, size: Dp, modifier: Modifier = Modifier) {
    val part = size * 0.7f
    Box(modifier.size(size)) {
        ZfSquare(first, part, Modifier.align(Alignment.TopStart), dark = true)
        Box(
            Modifier.align(Alignment.BottomEnd).size(part).clip(RoundedCornerShape(part * 0.25f)).background(MaterialTheme.colorScheme.surfaceVariant).padding(2.dp),
        ) { ZfSquare(second, part - 4.dp, dark = true) }
    }
}

/** Nút viên thuốc: [filled] = nền đen chữ trắng, không = nền tô mềm. */
@Composable
fun ZfPill(text: String, filled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick, modifier, shape = RoundedCornerShape(50),
        color = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    ) {
        Text(text, Modifier.padding(horizontal = 18.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Huy hiệu số đỏ (chưa đọc, thông báo). */
@Composable
fun ZfBadge(text: String, modifier: Modifier = Modifier) {
    Surface(modifier.defaultMinSize(minWidth = 18.dp, minHeight = 18.dp), shape = CircleShape, color = ZfRed) {
        Box(Modifier.padding(horizontal = 5.dp), Alignment.Center) {
            Text(text, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
