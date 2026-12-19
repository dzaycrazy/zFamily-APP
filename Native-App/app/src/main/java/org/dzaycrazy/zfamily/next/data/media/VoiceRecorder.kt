package org.dzaycrazy.zfamily.next.data.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.model.newUploadKey
import org.dzaycrazy.zfamily.next.domain.repo.VoiceCapture
import org.dzaycrazy.zfamily.next.domain.repo.VoiceState
import java.io.File
import javax.inject.Inject

/**
 * Ghi âm bằng MediaRecorder: AAC trong MP4 (audio/mp4), mono 44,1 kHz 64 kbps (~0,5 MB mỗi phút; server nhận tới 25 MB).
 * Dừng tự động sau 10 phút (trạng thái Ready: vẫn gửi được). Mỗi ViewModel một bản.
 */
class VoiceRecorder @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val staging: MediaStaging,
) : VoiceCapture {
    companion object { const val MAX_MS = 10 * 60 * 1000; const val MIN_MS = 700L }

    private val st = MutableStateFlow(VoiceState.Idle)
    override val state: StateFlow<VoiceState> = st.asStateFlow()
    private var rec: MediaRecorder? = null
    private var file: File? = null
    private var t0 = 0L
    private var frozenMs = 0L

    override fun elapsedMs(): Long = if (st.value == VoiceState.Recording) SystemClock.elapsedRealtime() - t0 else frozenMs

    @Synchronized
    override fun start(): Boolean {
        if (st.value != VoiceState.Idle) return false
        val f = staging.newVoiceFile()
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1); r.setAudioSamplingRate(44_100); r.setAudioEncodingBitRate(64_000)
            r.setMaxDuration(MAX_MS)
            r.setMaxFileSize(20L * 1024 * 1024)
            r.setOutputFile(f.absolutePath)
            r.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED || what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) stopInternal(keep = true)
            }
            r.prepare()
            r.start()
        } catch (e: Exception) {
            runCatching { r.release() }
            f.parentFile?.deleteRecursively()
            return false
        }
        rec = r; file = f; t0 = SystemClock.elapsedRealtime(); frozenMs = 0
        st.value = VoiceState.Recording
        return true
    }

    /** Dừng máy ghi. keep=false khi huỷ. Trả true nếu tệp dùng được. */
    @Synchronized
    private fun stopInternal(keep: Boolean): Boolean {
        val r = rec ?: return st.value == VoiceState.Ready
        frozenMs = SystemClock.elapsedRealtime() - t0
        rec = null
        val ok = try { r.stop(); true } catch (e: RuntimeException) { false } // stop() ném khi chưa thu được gì
        runCatching { r.release() }
        if (!ok || !keep || frozenMs < MIN_MS) { st.value = VoiceState.Idle; return false }
        st.value = VoiceState.Ready
        return true
    }

    @Synchronized
    override fun stop(): Boolean {
        if (st.value == VoiceState.Recording) stopInternal(keep = true)
        if (st.value != VoiceState.Ready) { dropFile(); return false }
        return true
    }

    @Synchronized
    override fun previewPath(): String? = if (st.value == VoiceState.Ready) file?.takeIf { it.isFile }?.absolutePath else null

    @Synchronized
    override fun finish(): LocalMedia? {
        if (st.value == VoiceState.Recording) stopInternal(keep = true)
        val f = file
        if (st.value != VoiceState.Ready || f == null || !f.isFile || f.length() < 100) { dropFile(); st.value = VoiceState.Idle; return null }
        val m = LocalMedia(AttKind.Voice, f.absolutePath, "thoai.m4a", "audio/mp4", f.length(), ((frozenMs + 500) / 1000).toInt().coerceAtLeast(1), newUploadKey())
        file = null; st.value = VoiceState.Idle
        return m
    }

    @Synchronized
    override fun cancel() {
        if (st.value == VoiceState.Recording) stopInternal(keep = false)
        dropFile(); st.value = VoiceState.Idle
    }

    private fun dropFile() { file?.parentFile?.deleteRecursively(); file = null }
}
