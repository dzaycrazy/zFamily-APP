package org.dzaycrazy.zfamily.next.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.repo.VoiceState
import org.dzaycrazy.zfamily.next.ui.icons.ZfIcons
import org.dzaycrazy.zfamily.next.ui.kit.ZfIconButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfSendButton
import org.dzaycrazy.zfamily.next.ui.kit.zfFadeClickable
import org.dzaycrazy.zfamily.next.ui.media.LocalMediaEnv
import org.dzaycrazy.zfamily.next.ui.media.PlayBadge
import org.dzaycrazy.zfamily.next.ui.media.clock
import org.dzaycrazy.zfamily.next.ui.media.extOf
import org.dzaycrazy.zfamily.next.ui.theme.ZfTheme
import org.dzaycrazy.zfamily.next.ui.theme.ZfThemeMode
import java.io.File

private val ReadOnlyFill = Color(0xFF1C1C1E)

/**
 * v1.0.0.92: tấm soạn tin bo góc trên theo ảnh v1.0.0.44, theo chủ đề Sáng/Tối của app dù khung chat luôn tối.
 * Chỉ có các nút đã làm được: ảnh, ghi âm, chụp, quay, tệp. [voiceBar] khác null thì thay cả hàng soạn.
 */
@Composable
internal fun ChatComposer(
    draft: String,
    onDraft: (String) -> Unit,
    queued: List<LocalMedia>,
    copying: Boolean,
    panelOpen: Boolean,
    onPanel: (Boolean) -> Unit,
    onSend: () -> Unit,
    onPhotos: () -> Unit,
    onFiles: () -> Unit,
    onCapture: (video: Boolean) -> Unit,
    onRecord: () -> Unit,
    onRemovePick: (Int) -> Unit,
    voiceBar: (@Composable () -> Unit)?,
) {
    val focus = LocalFocusManager.current
    BackHandler(panelOpen) { onPanel(false) }
    ZfTheme(dark = ZfThemeMode.dark) {
        val scheme = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = if (ZfThemeMode.dark) scheme.surfaceVariant else scheme.surface,
            contentColor = scheme.onSurface,
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                if (voiceBar != null) {
                    voiceBar()
                } else {
                    if (queued.isNotEmpty()) PickStrip(queued, onRemovePick)
                    if (copying) Text("Đang chép tệp", Modifier.padding(start = 20.dp, top = 8.dp), color = scheme.onSurfaceVariant, fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 11.dp), verticalAlignment = Alignment.Bottom) {
                        ZfIconButton(
                            if (panelOpen) ZfIcons.Close else ZfIcons.Plus,
                            if (panelOpen) "Đóng" else "Thêm",
                            { if (panelOpen) onPanel(false) else { focus.clearFocus(); onPanel(true) } },
                        )
                        BasicTextField(
                            draft,
                            onDraft,
                            Modifier.weight(1f).onFocusChanged { if (it.isFocused) onPanel(false) },
                            textStyle = TextStyle(color = scheme.onSurface, fontSize = 16.5.sp),
                            maxLines = 5,
                            cursorBrush = SolidColor(scheme.primary),
                            decorationBox = { field ->
                                Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 12.dp), Alignment.CenterStart) {
                                    if (draft.isEmpty()) Text("Nhắn tin", color = scheme.onSurfaceVariant, fontSize = 16.5.sp)
                                    field()
                                }
                            },
                        )
                        ZfIconButton(ZfIcons.Image, "Ảnh và video", onPhotos)
                        if (draft.isNotBlank() || queued.isNotEmpty()) {
                            Box(Modifier.size(48.dp).zfFadeClickable(enabled = !copying, onClick = onSend), Alignment.Center) {
                                Box(
                                    Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(scheme.primary.copy(alpha = if (copying) 0.4f else 1f)),
                                    Alignment.Center,
                                ) { Icon(ZfIcons.SendFilled, "Gửi", Modifier.size(24.dp), tint = scheme.onPrimary) }
                            }
                        } else {
                            ZfIconButton(ZfIcons.Mic, "Ghi âm", onRecord)
                        }
                    }
                    if (panelOpen) {
                        Row(Modifier.fillMaxWidth().padding(start = 11.dp, end = 11.dp, top = 15.dp, bottom = 14.dp)) {
                            PanelTile(ZfIcons.Camera, "Chụp ảnh", Modifier.weight(1f)) { onPanel(false); onCapture(false) }
                            PanelTile(ZfIcons.Video, "Quay video", Modifier.weight(1f)) { onPanel(false); onCapture(true) }
                            PanelTile(ZfIcons.File, "Gửi tệp", Modifier.weight(1f)) { onPanel(false); onFiles() }
                            PanelTile(ZfIcons.Mic, "Ghi âm", Modifier.weight(1f)) { onPanel(false); onRecord() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun tileFill(): Color =
    if (ZfThemeMode.dark) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.surfaceContainer

@Composable
private fun PanelTile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.zfFadeClickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp, 63.dp).clip(RoundedCornerShape(19.dp)).background(tileFill()), Alignment.Center) {
            Icon(icon, null, Modifier.size(24.dp))
        }
        Text(label, Modifier.padding(top = 8.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** Đoạn zFamily chỉ nhận thông báo nên không có ô soạn. */
@Composable
internal fun ReadOnlyBar() {
    Column(Modifier.fillMaxWidth().background(ReadOnlyFill).navigationBarsPadding()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(ZfIcons.ShieldCheck, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.padding(start = 17.dp)) {
                Text("Đoạn chat chính thức", fontSize = 13.6.sp, fontWeight = FontWeight.Bold)
                Text(
                    "zFamily chỉ gửi thông báo cho bạn — không ai nhắn được vào đây.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 15.sp,
                )
            }
        }
    }
}

/**
 * Thanh ghi âm thay cho ô soạn.
 * Đang ghi: Huỷ, thời gian, Dừng (để nghe lại), Gửi (gửi luôn).
 * Đã ghi: Huỷ, Nghe hoặc Tạm dừng, vị trí / tổng, Gửi.
 */
@Composable
internal fun VoiceBar(
    state: VoiceState, elapsed: () -> Long, previewPath: () -> String?,
    onCancel: () -> Unit, onStop: () -> Unit, onSend: () -> Unit, onError: (String) -> Unit,
) {
    var ms by remember { mutableStateOf(0L) }
    var pos by remember { mutableStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        while (state == VoiceState.Recording) { ms = elapsed(); delay(250) }
        ms = elapsed()
    }
    val player = remember(state) {
        if (state == VoiceState.Ready) previewPath()?.let { p -> PreviewPlayer(p) { playing = false; pos = 0 } } else null
    }
    DisposableEffect(player) { onDispose { player?.release(); playing = false; pos = 0 } }
    LaunchedEffect(playing) {
        while (playing) { pos = player?.positionMs() ?: 0; delay(200) }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onCancel) { Text("Huỷ") }
        if (state == VoiceState.Recording) {
            Text("Đang ghi " + clock((ms / 1000).toInt()), Modifier.weight(1f))
            TextButton(onStop) { Text("Dừng") }
        } else {
            TextButton(
                { playing = player?.toggle() == true; if (player?.failed == true) onError("Không phát được bản ghi") },
                enabled = player != null,
            ) { Text(if (playing) "Tạm dừng" else "Nghe") }
            Text(clock(pos / 1000) + " / " + clock((ms / 1000).toInt()), Modifier.weight(1f))
        }
        ZfSendButton(onSend)
    }
}

/** Dải xem trước các tệp đã chọn (đã nằm trong bộ nhớ app), bấm dấu x để bỏ. */
@Composable
private fun PickStrip(items: List<LocalMedia>, onRemove: (Int) -> Unit) {
    val env = LocalMediaEnv.current
    val ctx = LocalContext.current
    LazyRow(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(items, key = { _, m -> m.path }) { i, m ->
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).background(tileFill())) {
                if (m.kind == AttKind.Image || m.kind == AttKind.Video) {
                    AsyncImage(
                        model = ImageRequest.Builder(ctx).data(File(m.path)).size(192).build(),
                        contentDescription = null, imageLoader = env.imageLoader, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
                    )
                    if (m.kind == AttKind.Video) PlayBadge(Modifier.align(Alignment.Center).size(24.dp))
                } else {
                    Text(extOf(m.name), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Center))
                }
                Canvas(
                    Modifier.align(Alignment.TopEnd).padding(3.dp).size(20.dp).zfFadeClickable { onRemove(i) }.clip(CircleShape).background(Color(0xCC000000)),
                ) {
                    val a = size.width * 0.32f; val b = size.width * 0.68f
                    drawLine(Color.White, Offset(a, a), Offset(b, b), strokeWidth = 2f, cap = StrokeCap.Round)
                    drawLine(Color.White, Offset(a, b), Offset(b, a), strokeWidth = 2f, cap = StrokeCap.Round)
                }
            }
        }
    }
}
