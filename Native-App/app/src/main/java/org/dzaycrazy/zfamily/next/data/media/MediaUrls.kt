package org.dzaycrazy.zfamily.next.data.media

import java.net.URLEncoder

/** Ghép đường dẫn xem/tải của server (Docs/API.md §5). Mọi đường dẫn đều cần token: ảnh/video đi qua OkHttp của app. */
class MediaUrls(base: String) {
    private val b = base.trimEnd('/')
    private fun e(id: String) = URLEncoder.encode(id, "UTF-8")

    /** Ảnh thu nhỏ WebP; [w] là chiều rộng tối đa (px). */
    fun imageThumb(id: String, w: Int) = "$b/api/chat/image-thumb/${e(id)}?w=$w&fmt=webp"
    /**
     * Ảnh gốc dạng byte thô (GIF phải dùng bản này vì bản thu nhỏ mất hoạt hoạ; trình xem toàn màn hình cũng dùng).
     * KHÔNG dùng `/api/chat/image/<id>`: đường đó trả JSON có ảnh nhúng base64 cho web, Coil giải mã không được nên ảnh báo lỗi / mất.
     */
    fun image(id: String) = "$b/api/chat/image-thumb/${e(id)}?orig=1"
    fun video(id: String) = "$b/api/chat/video/${e(id)}"
    fun videoPoster(id: String, w: Int) = "$b/api/chat/video-poster/${e(id)}?w=$w"
    fun voice(id: String) = "$b/api/chat/voice/${e(id)}"
    fun file(id: String) = "$b/api/chat/file/${e(id)}"
    /** Gói "my" là sticker người dùng tự thêm, còn lại là bộ SVG dựng sẵn (server: chat-sticker.js). */
    fun sticker(pack: String, id: String) = if (pack == "my") "$b/api/chat/sticker/u/${e(id)}" else "$b/api/chat/sticker/b/${e(pack)}/${e(id)}.svg"

    /** Avatar server trả có thể là đường dẫn tương đối ("/api/account/media/avatar/x?v=1") hoặc URL đủ. */
    fun resolve(path: String): String = when {
        path.startsWith("http://") || path.startsWith("https://") -> path
        path.startsWith("/") -> b + path
        else -> "$b/$path"
    }
}
