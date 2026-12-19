package org.dzaycrazy.zfamily.next.ui.brand

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dzaycrazy.zfamily.next.R

/** Màn lúc mới mở app (chưa biết đã đăng nhập hay chưa): logo, tên và câu khẩu hiệu trên nền chung. */
@Composable
fun SplashScreen() {
    Box(Modifier.fillMaxSize()) {
        ZfBackdrop(sparkles = true)
        Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.logo_z), contentDescription = "zFamily", modifier = Modifier.size(132.dp))
            Spacer(Modifier.height(28.dp))
            ZfWordmark(44.sp)
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(36.dp).height(1.dp).background(Color(0x33FFFFFF)))
                Text("Together Stronger", Modifier.padding(horizontal = 12.dp), color = Color(0xFFC9CACE), fontSize = 15.sp, letterSpacing = 2.sp)
                Box(Modifier.width(36.dp).height(1.dp).background(Color(0x33FFFFFF)))
            }
        }
    }
}
