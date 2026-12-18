package org.dzaycrazy.zfamily.next.ui.call

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.call.CallPhase
import org.dzaycrazy.zfamily.next.call.CallUi
import org.dzaycrazy.zfamily.next.call.VideoHandles
import org.dzaycrazy.zfamily.next.domain.model.CallKind

private val Red = Color(0xFFC94A42)

/** Màn gọi toàn màn hình, vẽ đè lên điều hướng. Quyền CAMERA/RECORD_AUDIO do nơi gọi `onAccept` xin trước. */
@Composable
fun CallScreen(vm: CallViewModel, onAccept: (CallKind) -> Unit) {
    val ui by vm.ui.collectAsState()
    val video by vm.video.collectAsState()
    if (ui.phase == CallPhase.Idle) return
    BackHandler { /* đang gọi: nút Back không được cúp máy ngoài ý muốn */ }
    CallContent(ui, video, onAccept = { onAccept(ui.kind) }, vm)
}

@Composable
private fun CallContent(ui: CallUi, video: VideoHandles, onAccept: () -> Unit, vm: CallViewModel) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ui.startedAt) { while (ui.startedAt != null) { now = System.currentTimeMillis(); delay(1000) } }

    val showVideo = ui.kind == CallKind.Video && video.remote != null
    // clickable rỗng: chặn chạm xuyên xuống màn hình phía dưới
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0C)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}) {
        if (showVideo) VideoRenderer(video.remote, video.egl, Modifier.fillMaxSize())
        if (ui.kind == CallKind.Video && ui.cameraOn && video.local != null && ui.phase != CallPhase.Incoming) {
            VideoRenderer(
                video.local, video.egl, mirror = true, overlay = true,
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).size(width = 108.dp, height = 156.dp).clip(RoundedCornerShape(12.dp)),
            )
        }

        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Top) {
                Text(ui.peer, style = MaterialTheme.typography.headlineSmall, color = Color.White, modifier = Modifier.padding(top = if (showVideo) 4.dp else 96.dp))
                Text(status(ui, now), color = Color(0xFFB8B8BE), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
                ui.quality?.let { Text("$it · ${ui.rttMs} ms", color = Color(0xFF8A8A90), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 10.dp)) }
                ui.qualityNote?.let { Text(it, color = Color(0xFF8A8A90), style = MaterialTheme.typography.labelMedium) }
            }
            Controls(ui, onAccept, vm)
        }
    }
}

private fun status(ui: CallUi, now: Long): String = when {
    ui.phase == CallPhase.Incoming -> if (ui.kind == CallKind.Video) "Cuộc gọi video đến" else "Cuộc gọi đến"
    ui.phase == CallPhase.Outgoing -> "Đang gọi"
    ui.phase == CallPhase.Connecting -> "Đang kết nối"
    ui.phase == CallPhase.Ended -> ui.message ?: "Cuộc gọi kết thúc"
    ui.reconnecting -> "Đang kết nối lại"
    ui.startedAt != null -> ((now - ui.startedAt) / 1000).coerceAtLeast(0).let { "%02d:%02d".format(it / 60, it % 60) }
    else -> ""
}

@Composable
private fun Controls(ui: CallUi, onAccept: () -> Unit, vm: CallViewModel) {
    when (ui.phase) {
        CallPhase.Incoming -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Button(vm::decline, colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color.White)) { Text("Từ chối") }
            Button(onAccept) { Text("Trả lời") }
        }
        CallPhase.Ended -> Unit
        else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton({ vm.setMic(!ui.micMuted) }) { Text(if (ui.micMuted) "Mở mic" else "Tắt mic") }
                FilledTonalButton({ vm.setSpeaker(!ui.speakerOn) }) { Text(if (ui.speakerOn) "Loa ngoài: bật" else "Loa ngoài: tắt") }
            }
            if (ui.kind == CallKind.Video) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton({ vm.setCamera(!ui.cameraOn) }) { Text(if (ui.cameraOn) "Tắt camera" else "Mở camera") }
                FilledTonalButton(vm::switchCamera) { Text("Đổi camera") }
            }
            Button(vm::hangUp, colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color.White)) { Text("Kết thúc") }
        }
    }
}
