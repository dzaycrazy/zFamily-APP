package org.dzaycrazy.zfamily.next.ui.chat

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.data.media.CaptureFiles
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.MAX_MEDIA_PER_MSG
import org.dzaycrazy.zfamily.next.domain.model.MsgExtra
import org.dzaycrazy.zfamily.next.domain.model.PresenceText
import org.dzaycrazy.zfamily.next.domain.repo.VoiceState
import org.dzaycrazy.zfamily.next.ui.kit.zfFadeClickable
import org.dzaycrazy.zfamily.next.ui.media.LocalMediaEnv
import org.dzaycrazy.zfamily.next.ui.media.MediaActions
import org.dzaycrazy.zfamily.next.ui.media.VoiceController
import java.io.File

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
    val rows = st.rows
    val conv = st.conv
    val listState = rememberLazyListState()
    var draft by remember { mutableStateOf("") }
    var panel by rememberSaveable { mutableStateOf(false) }
    // Đồng hồ cho dòng "Truy cập N phút trước" ở đầu đoạn
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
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

    fun openMap(l: MsgExtra.Location) {
        val point = "${l.lat},${l.lon}"
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$point?q=$point")))
        } catch (e: ActivityNotFoundException) {
            vm.reportNotice("Không có ứng dụng bản đồ")
        }
    }

    val ai = conv?.kind == "ai"
    val peer = if (conv?.kind == "dm") conv.members.firstOrNull { it != st.me } else null
    val call: ((Boolean) -> Unit)? = conv?.takeIf { it.callable }?.let { c ->
        { video -> onCall(c.id, c.name, if (video) CallKind.Video else CallKind.Voice) }
    }
    val actions = ChatActions(
        media = MediaActions(
            openImages = onImages, openVideo = onVideo, openFile = vm::open, toggleVoice = { voice.toggle(it.id) },
            playingVoice = playing, downloading = downloading,
        ),
        openProfile = onProfile,
        openLocation = ::openMap,
        callBack = call,
        retry = vm::retry,
        discard = vm::discard,
    )

    // Đang ở đáy (chỉ số nhỏ vì danh sách đảo chiều) thì bám theo tin mới; đang đọc tin cũ thì giữ nguyên chỗ.
    // Một tin mới có thể thêm hai dòng (giờ và tin) nên ngưỡng là 2.
    LaunchedEffect(rows.firstOrNull()?.key) { if (listState.firstVisibleItemIndex <= 2) listState.animateScrollToItem(0) }
    // Cuộn tới gần tin cũ nhất đã có thì tải trang cũ hơn.
    LaunchedEffect(listState, rows.size, st.hasMore) {
        if (!st.hasMore || rows.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { if (it >= rows.size - 3) vm.loadOlder() }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ChatHeader(
            title = conv?.name.orEmpty(),
            subtitle = when {
                conv == null -> ""
                conv.kind == "dm" -> PresenceText.label(st.peerPresence, now)
                conv.kind == "group" -> "${conv.members.size} thành viên"
                conv.kind == "official" -> "Đoạn chat chính thức"
                else -> "Trợ lý AI cá nhân · chỉ bạn xem được"
            },
            onBack = onBack,
            onProfile = peer?.let { user -> { onProfile(user) } },
            onVoiceCall = call?.let { start -> { start(false) } },
            onVideoCall = call?.let { start -> { start(true) } },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                reverseLayout = true,
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(rows, key = { _, r -> r.key }) { i, row ->
                    // Danh sách xếp mới đến cũ nên dòng đứng trước về thời gian là i + 1
                    val roomy = !ai && (isMediaRow(row) || rows.getOrNull(i + 1)?.let(::isMediaRow) == true)
                    ChatRowView(row, st.me, ai, roomy, (row as? ChatRow.Pending)?.let { progress[it.p.clientId] }, actions)
                }
            }
            if (conv != null && conv.lastFrom.isEmpty() && rows.isEmpty()) {
                Text(
                    "Chưa có tin nhắn nào. Bắt đầu trò chuyện đi!",
                    Modifier.align(Alignment.TopCenter).padding(24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center,
                )
            }
        }
        notice?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.fillMaxWidth().zfFadeClickable { vm.dismissNotice() }.padding(horizontal = 14.dp, vertical = 6.dp))
        }
        if (conv?.readOnly == true) {
            ReadOnlyBar()
        } else {
            ChatComposer(
                draft = draft,
                onDraft = { draft = it },
                queued = queued,
                copying = copying,
                panelOpen = panel,
                onPanel = { panel = it },
                onSend = { vm.send(draft) { draft = "" } },
                onPhotos = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                onFiles = { filePicker.launch(arrayOf("*/*")) },
                onCapture = ::capture,
                onRecord = ::startRecording,
                onRemovePick = vm::removePick,
                voiceBar = if (voiceState != VoiceState.Idle) {
                    { VoiceBar(voiceState, vm::voiceElapsedMs, vm::voicePreviewPath, onCancel = vm::cancelVoice, onStop = vm::stopVoice, onSend = vm::sendVoice, onError = vm::reportNotice) }
                } else null,
            )
        }
    }
}
