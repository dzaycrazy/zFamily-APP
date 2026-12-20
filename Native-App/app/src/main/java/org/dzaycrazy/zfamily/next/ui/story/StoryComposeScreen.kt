package org.dzaycrazy.zfamily.next.ui.story

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfHint
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfSection
import org.dzaycrazy.zfamily.next.ui.kit.ZfSegmented
import org.dzaycrazy.zfamily.next.ui.kit.ZfTopBar
import org.dzaycrazy.zfamily.next.ui.media.LocalMediaEnv
import org.dzaycrazy.zfamily.next.ui.sample.Sample

private const val CAPTION_MAX = 200
private val AUDIENCES = listOf("Bạn bè", "Chọn người xem", "Tất cả mọi người")

/**
 * Đăng story mới (UI tĩnh, `story-markup.html` → `storyCreateModal`): thẻ 9:16 chọn ảnh/video bằng trình chọn của hệ thống,
 * chú thích tối đa 200 ký tự, Ai được xem (Bạn bè / Chọn người xem / Tất cả mọi người), nút Đăng, ghi chú 24 giờ.
 * Nút Đăng chưa gửi gì lên server, chỉ đóng màn.
 */
@Composable
fun StoryComposeScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val env = LocalMediaEnv.current
    var uri by rememberSaveable { mutableStateOf("") }
    var isVideo by rememberSaveable { mutableStateOf(false) }
    var caption by rememberSaveable { mutableStateOf("") }
    var audience by rememberSaveable { mutableStateOf(0) }
    val picked = remember { mutableStateListOf<String>() }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) {
            uri = u.toString()
            isVideo = ctx.contentResolver.getType(u)?.startsWith("video") == true
        }
    }
    fun choose() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))

    val ready = uri.isNotEmpty() && (audience != 1 || picked.isNotEmpty())

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        ZfTopBar("Đăng story mới", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().padding(top = 16.dp), Alignment.Center) {
                Box(
                    Modifier.fillMaxWidth(0.58f).aspectRatio(9f / 16f).clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(14.dp))
                        .clickable { choose() },
                    Alignment.Center,
                ) {
                    if (uri.isEmpty()) {
                        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("+", fontSize = 36.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Chọn ảnh hoặc video", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Ảnh · GIF · Video tối đa 60 giây", Modifier.padding(top = 4.dp),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        AsyncImage(
                            model = ImageRequest.Builder(ctx).data(uri).size(720).build(),
                            contentDescription = null, imageLoader = env.imageLoader,
                            contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
                        )
                        if (isVideo) {
                            Text(
                                "Video", Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surface)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
            if (uri.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    TextButton({ choose() }) { Text("Đổi") }
                    TextButton({ uri = ""; isVideo = false }) { Text("Bỏ ảnh/video này") }
                }
            }

            OutlinedTextField(
                value = caption, onValueChange = { if (it.length <= CAPTION_MAX) caption = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Thêm chú thích (không bắt buộc)") }, maxLines = 4,
                supportingText = { if (caption.isNotEmpty()) Text("${caption.length}/$CAPTION_MAX") },
            )

            ZfSection("Ai được xem")
            ZfSegmented(AUDIENCES, audience, { audience = it })
            if (audience == 1) FriendPicker(picked) { u -> if (u in picked) picked.remove(u) else picked.add(u) }
            ZfHint("Tin của bạn sẽ hiển thị trong 24 giờ.")
        }
        ZfButton("Đăng", onBack, enabled = ready, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp))
    }
}

/** Danh sách bạn bè có ô chọn, dùng khi "Chọn người xem" / "Tùy chỉnh". Dòng đầu báo số người đã chọn hoặc nhắc chọn ít nhất 1. */
@Composable
fun FriendPicker(selected: List<String>, onToggle: (String) -> Unit) {
    Column {
        Text(
            if (selected.isEmpty()) "Chọn ít nhất 1 người" else "${selected.size} người",
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Sample.people.forEach { p ->
            Row(
                Modifier.fillMaxWidth().clickable { onToggle(p.user) }.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ZfLetter(p.name, 36.dp, Modifier.padding(end = 12.dp))
                Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Checkbox(checked = p.user in selected, onCheckedChange = null)
            }
        }
    }
}
