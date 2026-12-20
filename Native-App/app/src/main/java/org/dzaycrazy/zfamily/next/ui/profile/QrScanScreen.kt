package org.dzaycrazy.zfamily.next.ui.profile

import android.view.LayoutInflater
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.dzaycrazy.zfamily.next.R
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton

/**
 * Màn "Quét Mã QR" (UI tĩnh). Phần nhìn là layout XML `view_qr_scan.xml` (nền đen thay chỗ xem trước camera, khung quét Java
 * `ScanFrameView`, dòng hướng dẫn) nhúng bằng AndroidView; thanh tiêu đề và nút "Chọn ảnh" vẽ bằng Compose phía trên.
 * Chưa mở camera, chưa đọc mã, chưa xin quyền CAMERA: nút "Chọn ảnh" mới chỉ mở trình chọn ảnh hệ thống.
 */
@Composable
fun QrScanScreen(onBack: () -> Unit) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { /* đọc mã trong ảnh: làm ở giai đoạn logic */ }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx -> LayoutInflater.from(ctx).inflate(R.layout.view_qr_scan, null, false) },
        )
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Quét Mã QR", Modifier.weight(1f).padding(start = 12.dp), color = Color.White, style = MaterialTheme.typography.titleMedium)
            TextButton(onBack) { Text("Đóng", color = Color.White) }
        }
        ZfButton(
            "Chọn ảnh", { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, filled = false,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 32.dp),
        )
    }
}
