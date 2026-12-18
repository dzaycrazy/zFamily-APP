package org.dzaycrazy.zfamily.next.ui.media

import androidx.compose.runtime.staticCompositionLocalOf
import coil.ImageLoader
import okhttp3.OkHttpClient
import org.dzaycrazy.zfamily.next.data.media.AvatarStore
import org.dzaycrazy.zfamily.next.data.media.MediaUrls
import org.dzaycrazy.zfamily.next.di.ServerUrl
import javax.inject.Inject
import javax.inject.Singleton

/** Những thứ giao diện cần để vẽ ảnh/avatar/video có token: Activity tiêm một lần rồi cấp xuống qua [LocalMediaEnv]. */
@Singleton
class MediaEnv @Inject constructor(
    val imageLoader: ImageLoader,
    val http: OkHttpClient,
    val avatarStore: AvatarStore,
    @ServerUrl serverUrl: String,
) {
    val urls = MediaUrls(serverUrl)
}

val LocalMediaEnv = staticCompositionLocalOf<MediaEnv> { error("MediaEnv chưa được cấp") }
