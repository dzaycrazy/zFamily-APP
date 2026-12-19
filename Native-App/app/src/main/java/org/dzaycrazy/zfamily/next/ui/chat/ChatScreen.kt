package org.dzaycrazy.zfamily.next.ui.chat

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.io.File
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.MAX_MEDIA_PER_MSG
import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.data.media.CaptureFiles
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.repo.VoiceState
import org.dzaycrazy.zfamily.next.ui.media.PlayBadge
import org.dzaycrazy.zfamily.next.ui.media.clock
import org.dzaycrazy.zfamily.next.ui.media.extOf
import org.dzaycrazy.zfamily.next.ui.media.Avatar
import org.dzaycrazy.zfamily.next.ui.media.AttachmentsView
import org.dzaycrazy.zfamily.next.ui.media.LocalMediaEnv
import org.dzaycrazy.zfamily.next.ui.media.LocalMediaView
import org.dzaycrazy.zfamily.next.ui.media.MediaActions
import org.dzaycrazy.zfamily.next.ui.media.VoiceController
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.PendingMsg
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private fun hhmm(ms: Long): String = if (ms <= 0) "" else HHMM.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

@Composable
fun ChatScreen(
    onBack: () -> Unit,
    onCall: (cid: String, peer: String, kind: CallKind) -> Unit,
    onImages: (ids: List<String>, index: Int) -> Unit,
    onVideo: (id: String) -> Unit,
    onProfile: (user: String) -> Unit,
    vm: ChatViewModel = hiltViewModel(),
) {
    val st by vm.ui.collectAsStateWithLifecycle()
    val queued by vm.draft.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val copying by vm.copying.collectAsStateWithLifecycle()
    val voiceState by vm.voiceState.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val downloading by vm.downloading.collectAsStateWithLifecycle()
    val items = st.newestFirst
    val conv = st.conv
    val listState = rememberLazyListState()
    var draft by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val env = LocalMediaEnv.current

    // Phát thoại: một trình phát dùng chung cho cả màn
    var playing by remember { mutableStateOf<String?>(null) }
    val voice = remember { VoiceController(ctx, env) { playing = it } }
    DisposableEffect(Unit) { onDispose { voice.release() } }

    // Mở tệp sau khi tải xong
    LaunchedEffect(Unit) {
        vm.openFile.collect { f ->
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(f.uri), f.mime.ifEmpty { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try { ctx.startActivity(i) } catch (e: ActivityNotFoundException) { vm.reportNotice("Không có ứng dụng nào mở được tệp này") }
        }
    }

    // Trình chọn ảnh/video của hệ thống (không cần xin quyền đọc thư viện). Giới hạn của Android 13+ có thể nhỏ hơn 10.
    val photoLimit = if (Build.VERSION.SDK_INT >= 33) minOf(MAX_MEDIA_PER_MSG, MediaStore.getPickImagesMaxLimit()) else MAX_MEDIA_PER_MSG
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(photoLimit.coerceAtLeast(2))) { vm.addPicks(it.map(Uri::toString)) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.addPicks(it.map(Uri::toString)) }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startVoice() else vm.reportNotice("Cần quyền micro để ghi âm")
    }
    fun startRecording() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.startVoice()
        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    // Chụp ảnh / quay video bằng máy ảnh hệ thống. Tệp ra ở cache/cap, rồi chép vào bản nháp như ảnh chọn từ thư viện.
    // Đường dẫn tệp đang chụp phải sống qua việc Activity bị tạo lại khi máy ảnh chạy (rememberSaveable).
    var capPath by rememberSaveable { mutableStateOf<String?>(null) }
    var capVideo by rememberSaveable { mutableStateOf(false) }
    fun finishCapture(ok: Boolean) {
        val p = capPath ?: return
        capPath = null
        val f = File(p)
        if (ok && f.length() > 0) vm.addCaptured(CaptureFiles.uri(ctx, f).toString(), p) else f.delete()
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { finishCapture(it) }
    val takeVideo = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { finishCapture(it) }
    fun launchCapture(video: Boolean) {
        val f = CaptureFiles.create(ctx, video)
        capPath = f.absolutePath
        val uri = CaptureFiles.uri(ctx, f)
        try {
            if (video) takeVideo.launch(uri) else takePhoto.launch(uri)
        } catch (e: ActivityNotFoundException) {
            f.delete(); capPath = null
            vm.reportNotice("Không có ứng dụng máy ảnh")
        }
    }
    // Manifest có khai CAMERA nên phải được cấp quyền lúc chạy, nếu không mở máy ảnh hệ thống sẽ bị từ chối.
    val camPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCapture(capVideo) else vm.reportNotice("Cần quyền máy ảnh để chụp")
    }
    fun capture(video: Boolean) {
        capVideo = video
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCapture(video)
        else camPermission.launch(Manifest.permission.CAMERA)
    }

    val actions = MediaActions(
        openImages = onImages, openVideo = onVideo, openFile = vm::open, toggleVoice = { voice.toggle(it.id) },
        playingVoice = playing, downloading = downloading,
    )

    // Đang ở đáy (chỉ số 0 vì danh sách đảo chiều) thì tự bám theo tin mới; đang đọc tin cũ thì giữ nguyên chỗ.
    LaunchedEffect(items.firstOrNull()?.key) { if (listState.firstVisibleItemIndex <= 1) listState.animateScrollToItem(0) }
    // Chạm tới tin cũ nhất đã có thì tải trang cũ hơn.
    LaunchedEffect(listState, items.size, st.hasMore) {
        if (st.hasMore && items.isNotEmpty()) {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (last >= items.size - 3) vm.loadOlder()
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onBack) { Text("Quay lại") }
            val peer = if (conv?.kind == "dm") conv.members.firstOrNull { it != st.me } else null
            // Đoạn chat riêng: bấm avatar hoặc tên để xem hồ sơ người kia
            Row(
                Modifier.weight(1f).then(if (peer != null) Modifier.clickable { onProfile(peer) } else Modifier),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (conv != null) Avatar(peer, conv.name, 32.dp, Modifier.padding(end = 10.dp))
                Text(conv?.name.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (conv?.callable == true) {
                TextButton({ onCall(conv.id, conv.name, CallKind.Voice) }) { Text("Gọi") }
                TextButton({ onCall(conv.id, conv.name, CallKind.Video) }) { Text("Video") }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            reverseLayout = true,
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(items, key = { it.key }) { item ->
                when (item) {
                    is ChatItem.Message -> Bubble(item.m, mine = item.m.from == st.me, group = conv?.kind == "group", actions = actions)
                    is ChatItem.Pending -> PendingBubble(item.p, progress[item.p.clientId], vm::retry, vm::discard)
                }
            }
        }
        notice?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.fillMaxWidth().clickable { vm.dismissNotice() }.padding(horizontal = 14.dp, vertical = 6.dp))
        }
        if (conv?.readOnly == true) {
            Box(Modifier.fillMaxWidth().padding(14.dp), Alignment.Center) { Text("Chỉ đọc", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else if (voiceState != VoiceState.Idle) {
            VoiceBar(voiceState, vm::voiceElapsedMs, vm::voicePreviewPath, onCancel = vm::cancelVoice, onStop = vm::stopVoice, onSend = vm::sendVoice, onError = vm::reportNotice)
        } else {
            if (queued.isNotEmpty()) PickStrip(queued, vm::removePick)
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.Bottom) {
                Box {
                    TextButton({ menu = true }) { Text("Thêm") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Ảnh và video") }, onClick = {
                            menu = false
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        })
                        DropdownMenuItem({ Text("Chụp ảnh") }, onClick = { menu = false; capture(false) })
                        DropdownMenuItem({ Text("Quay video") }, onClick = { menu = false; capture(true) })
                        DropdownMenuItem({ Text("Tệp") }, onClick = { menu = false; filePicker.launch(arrayOf("*/*")) })
                        DropdownMenuItem({ Text("Ghi âm") }, onClick = { menu = false; startRecording() })
                    }
                }
                OutlinedTextField(draft, { draft = it }, placeholder = { Text("Tin nhắn") }, modifier = Modifier.weight(1f), maxLines = 5)
                TextButton({ vm.send(draft) { draft = "" } }, enabled = (draft.isNotBlank() || queued.isNotEmpty()) && !copying) { Text(if (copying) "Đang chép" else "Gửi") }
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
private fun VoiceBar(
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
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onCancel) { Text("Huỷ") }
        if (state == VoiceState.Recording) {
            Text("Đang ghi " + clock((ms / 1000).toInt()), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
            TextButton(onStop) { Text("Dừng") }
        } else {
            TextButton(
                { playing = player?.toggle() == true; if (player?.failed == true) onError("Không phát được bản ghi") },
                enabled = player != null,
            ) { Text(if (playing) "Tạm dừng" else "Nghe") }
            Text(
                clock(pos / 1000) + " / " + clock((ms / 1000).toInt()),
                Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface,
            )
        }
        TextButton(onSend) { Text("Gửi") }
    }
}

/** Dải xem trước các tệp đã chọn (đã nằm trong bộ nhớ app), bấm dấu x để bỏ. */
@Composable
private fun PickStrip(items: List<LocalMedia>, onRemove: (Int) -> Unit) {
    val env = LocalMediaEnv.current
    val ctx = LocalContext.current
    LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(items, key = { _, m -> m.path }) { i, m ->
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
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
                    Modifier.align(Alignment.TopEnd).padding(3.dp).size(20.dp).clip(RoundedCornerShape(50)).background(Color(0xCC000000)).clickable { onRemove(i) },
                ) {
                    val a = size.width * 0.32f; val b = size.width * 0.68f
                    drawLine(Color.White, Offset(a, a), Offset(b, b), strokeWidth = 2f, cap = StrokeCap.Round)
                    drawLine(Color.White, Offset(a, b), Offset(b, a), strokeWidth = 2f, cap = StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
private fun Bubble(m: Msg, mine: Boolean, group: Boolean, actions: MediaActions) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
        if (group && !mine) Avatar(m.from, m.from, 28.dp, Modifier.padding(end = 6.dp))
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (group && !mine) Text(m.from, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp, bottom = 2.dp))
            Surface(shape = RoundedCornerShape(14.dp), color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant) {
                val fg = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = 290.dp)) {
                    if (m.deleted) {
                        Text("Tin đã xoá", color = fg.copy(alpha = 0.6f))
                    } else {
                        if (m.atts.isNotEmpty()) AttachmentsView(m.atts, fg, actions, Modifier.padding(bottom = if (m.text.isNotEmpty()) 6.dp else 0.dp))
                        if (m.text.isNotEmpty()) Text(m.text, color = fg)
                    }
                    Text(hhmm(m.time), color = fg.copy(alpha = 0.5f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.End))
                }
            }
        }
    }
}

@Composable
private fun PendingBubble(p: PendingMsg, progress: Float?, onRetry: (String) -> Unit, onDiscard: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = 290.dp)) {
                if (p.media.isNotEmpty()) LocalMediaView(p.media, progress, MaterialTheme.colorScheme.onSurface)
                if (p.text.isNotEmpty()) Text(p.text, Modifier.padding(top = if (p.media.isNotEmpty()) 6.dp else 0.dp))
            }
        }
        if (p.failed) {
            Text(p.error ?: "Gửi không được", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            Row {
                TextButton({ onRetry(p.clientId) }) { Text("Gửi lại") }
                TextButton({ onDiscard(p.clientId) }) { Text("Bỏ") }
            }
        } else {
            val pct = progress?.let { " " + (it * 100).toInt() + "%" }.orEmpty()
            Text("Đang gửi$pct", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
