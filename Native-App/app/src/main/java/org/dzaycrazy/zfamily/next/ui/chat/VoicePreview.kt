package org.dzaycrazy.zfamily.next.ui.chat

import android.media.AudioAttributes
import android.media.MediaPlayer

/** Phát thử bản ghi âm local trước khi gửi. Một bản cho một tệp; gọi [release] khi bỏ. */
class PreviewPlayer(private val path: String, private val onEnd: () -> Unit) {
    private var mp: MediaPlayer? = null
    var failed = false
        private set

    /** Vị trí đang phát (ms). */
    fun positionMs(): Int = try { mp?.currentPosition ?: 0 } catch (e: IllegalStateException) { 0 }

    /** Đổi giữa phát và tạm dừng. Trả true nếu sau lệnh này đang phát. */
    fun toggle(): Boolean {
        val p = mp ?: open() ?: return false
        return try {
            if (p.isPlaying) { p.pause(); false } else { p.start(); true }
        } catch (e: IllegalStateException) {
            failed = true; release(); false
        }
    }

    private fun open(): MediaPlayer? {
        val p = MediaPlayer()
        return try {
            p.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            p.setDataSource(path)
            p.setOnCompletionListener { it.seekTo(0); onEnd() }
            p.prepare() // tệp local vài trăm KB: đồng bộ là đủ nhanh
            mp = p
            p
        } catch (e: Exception) {
            runCatching { p.release() }
            failed = true
            null
        }
    }

    fun release() {
        val p = mp ?: return
        mp = null
        runCatching { p.release() }
    }
}
