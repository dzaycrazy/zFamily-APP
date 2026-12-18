package org.dzaycrazy.zfamily.next.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Gray = darkColorScheme(
    background = Color(0xFF0E0E0F),
    surface = Color(0xFF0E0E0F),
    surfaceVariant = Color(0xFF1B1B1D),
    primary = Color(0xFFD0D0D4),
    onPrimary = Color(0xFF111111),
    onBackground = Color(0xFFECECEE),
    onSurface = Color(0xFFECECEE),
    onSurfaceVariant = Color(0xFF9A9AA0),
    outlineVariant = Color(0xFF2A2A2D),
    error = Color(0xFFE5736B),
)

@Composable
fun ZfTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Gray, content = content)
