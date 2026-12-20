package org.dzaycrazy.zfamily.next.ui.profile

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfEmpty
import org.dzaycrazy.zfamily.next.ui.kit.ZfNotice
import org.dzaycrazy.zfamily.next.ui.kit.ZfTopBar
import org.dzaycrazy.zfamily.next.ui.widget.CropView
import kotlin.math.roundToInt

/** Kích thước tối đa sau khi cắt, đúng `MEDIA_CFG` của web: ảnh đại diện 2160 vuông, ảnh bìa 3840x1280. */
private const val AVATAR_MAX = 2160
private const val BANNER_MAX = 3840

/**
 * Chỉnh ảnh đại diện / ảnh bìa trước khi tải lên (`kind` = "avatar" | "banner"): chọn ảnh bằng trình chọn hệ thống, cắt bằng View Java
 * [CropView] (kéo, chụm, thanh Thu phóng 100–400%). "Áp dụng" cắt thật ra Bitmap và báo kích thước; CHƯA tải lên server, kết quả bị bỏ.
 */
@Composable
fun CropScreen(kind: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val avatar = kind == "avatar"
    var picked by remember { mutableStateOf<Uri?>(null) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var view by remember { mutableStateOf<CropView?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var notice by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked = it }
    fun choose() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    LaunchedEffect(Unit) { choose() }
    LaunchedEffect(picked) {
        val u = picked ?: return@LaunchedEffect
        // Coil đọc cả hướng xoay EXIF; thu nhỏ về 2048 để không nạp ảnh gốc hàng chục MB vào bộ nhớ
        val req = ImageRequest.Builder(ctx).data(u).size(2048).allowHardware(false).build()
        bitmap = (Coil.imageLoader(ctx).execute(req) as? SuccessResult)?.drawable?.toBitmap()
        if (bitmap == null) notice = "Không đọc được ảnh"
    }
    LaunchedEffect(notice) { if (notice.isNotEmpty()) { delay(2200); notice = "" } }
    LaunchedEffect(done) { if (done) { delay(1200); onBack() } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            ZfTopBar(
                "Chỉnh ảnh", onBack = onBack, action = "Áp dụng", actionEnabled = bitmap != null && !done,
                onAction = {
                    val out = view?.crop(if (avatar) AVATAR_MAX else BANNER_MAX)
                    if (out != null) {
                        notice = "Đã cắt ảnh ${out.width}×${out.height}"
                        out.recycle()
                        done = true
                    }
                },
            )
            val b = bitmap
            if (b == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    if (picked == null) ZfButton("Chọn ảnh", { choose() }) else ZfEmpty("Đang tải")
                }
            } else {
                AndroidView(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    factory = { c ->
                        CropView(c).apply {
                            setShape(if (avatar) 1f else 3f, avatar)
                            setListener { z -> zoom = z }
                            view = this
                        }
                    },
                    update = { v -> if (v.tag !== b) { v.tag = b; v.setBitmap(b) } },
                )
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Thu phóng", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = zoom, onValueChange = { zoom = it; view?.setZoom(it) }, valueRange = 1f..CropView.MAX_ZOOM,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    )
                    Text("${(zoom * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ view?.reset() }) { Text("Đặt lại") }
                }
            }
        }
        ZfNotice(notice, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp))
    }
}
