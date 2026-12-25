package org.dzaycrazy.zfamily.next.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** Đỏ của huy hiệu chưa đọc, giống `--red` của web (chủ đề Trắng). */
val ZfRed = Color(0xFFDC2626)

/**
 * Chế độ giao diện của các tab, Cài đặt và hồ sơ: Sáng (mặc định, như chủ đề Trắng của web) hoặc Tối. Chỉ giữ trong bộ nhớ,
 * chưa lưu bền (UI tĩnh). Chat, xem ảnh/video, story, quét QR và cuộc gọi luôn tối qua [ZfDark], như ảnh tham chiếu.
 */
object ZfThemeMode {
    var dark by mutableStateOf(false)
}

private val Dark = darkColorScheme(
    background = Color(0xFF0E0E0F),
    surface = Color(0xFF0E0E0F),
    surfaceVariant = Color(0xFF1B1B1D),
    primary = Color(0xFFD0D0D4),
    onPrimary = Color(0xFF111111),
    onBackground = Color(0xFFECECEE),
    onSurface = Color(0xFFECECEE),
    onSurfaceVariant = Color(0xFF9A9AA0),
    outlineVariant = Color(0xFF2A2A2D),
    secondaryContainer = Color(0xFF242427),
    onSecondaryContainer = Color(0xFFECECEE),
    error = Color(0xFFE5736B),
)

// Màu lấy từ ảnh tham chiếu v51.140 (nền #F5F5F5, thẻ trắng, khối xám #E4E4E4, nút đen #0B0B0B)
private val Light = lightColorScheme(
    background = Color(0xFFF5F5F5),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE4E4E4),
    primary = Color(0xFF0B0B0B),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF3A3A3C),
    secondaryContainer = Color(0xFFE4E4E4),
    onSecondaryContainer = Color(0xFF0B0B0B),
    onBackground = Color(0xFF0B0B0B),
    onSurface = Color(0xFF0B0B0B),
    onSurfaceVariant = Color(0xFF6B6B70),
    outline = Color(0xFFBDBDBD),
    outlineVariant = Color(0xFFDADADA),
    error = Color(0xFFDC2626),
    inversePrimary = Color(0xFFBDBDBD),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF0F0F0),
    surfaceContainerHigh = Color(0xFFEDEDED),
    surfaceContainerHighest = Color(0xFFE4E4E4),
)

@Composable
fun ZfTheme(dark: Boolean = false, content: @Composable () -> Unit) = MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)

/** Màn luôn tối bất kể [ZfThemeMode]: theme tối kèm nền phủ kín. */
@Composable
fun ZfDark(content: @Composable () -> Unit) = ZfTheme(dark = true) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
}
