package org.dzaycrazy.zfamily.next.data.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Nhận tin FCM. Android đánh thức tiến trình (chạy ZFamilyApp.onCreate trước) rồi gọi [onMessageReceived] trên luồng nền,
 * có chừng 10 giây: việc ở đây chỉ là đăng thông báo / đổ chuông, không gọi mạng.
 */
@AndroidEntryPoint
class ZfMessagingService : FirebaseMessagingService() {
    @Inject lateinit var handler: PushHandler
    @Inject lateinit var registry: FcmRegistry

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        if (data.isEmpty()) return
        runBlocking { withTimeoutOrNull(8_000) { runCatching { handler.handle(data) } } }
    }

    override fun onNewToken(token: String) { registry.onNewToken(token) }
}
