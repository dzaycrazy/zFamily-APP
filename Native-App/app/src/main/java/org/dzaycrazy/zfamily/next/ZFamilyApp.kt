package org.dzaycrazy.zfamily.next

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.call.CallManager
import org.dzaycrazy.zfamily.next.data.push.FcmRegistry
import org.dzaycrazy.zfamily.next.data.repo.SyncManager
import org.dzaycrazy.zfamily.next.di.ApplicationScope
import org.dzaycrazy.zfamily.next.domain.repo.AuthRepository
import org.dzaycrazy.zfamily.next.notify.AppVisibility
import org.dzaycrazy.zfamily.next.notify.Channels
import org.dzaycrazy.zfamily.next.notify.ServiceController
import javax.inject.Inject

@HiltAndroidApp
class ZFamilyApp : Application() {
    @Inject lateinit var sync: SyncManager
    /** Phải tạo ngay lúc mở app để nghe cuộc gọi đến, kể cả khi chưa mở màn hình nào. */
    @Inject lateinit var calls: CallManager
    @Inject lateinit var services: ServiceController
    @Inject lateinit var auth: AuthRepository
    @Inject lateinit var fcm: FcmRegistry
    @Inject @field:ApplicationScope lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        // @HiltAndroidApp đã tiêm ở super.onCreate()
        Channels.ensure(this)
        AppVisibility.install()
        sync.start()
        calls.start()
        services.start()
        fcm.start(auth.session)
        // Tiến trình có thể được FCM hoặc BOOT_COMPLETED đánh thức mà không có màn hình nào: tự khôi phục phiên để SSE và cuộc gọi chạy.
        // (restore chỉ làm một lần, giao diện gọi thêm cũng không sao.)
        scope.launch { auth.restore() }
    }
}
