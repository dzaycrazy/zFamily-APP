package org.dzaycrazy.zfamily.next.data.media

import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.model.MAX_MEDIA_BYTES
import java.io.File
import java.io.RandomAccessFile

/** Trạng thái một lượt upload trên server: các khối đã nhận (chỉ số → kích cỡ) và việc ghép khối (nếu có). */
class UploadStatus(val parts: Map<Int, Long>, val jobState: String?, val jobId: String?, val jobMessage: String?)

/** `state`: "done" | "run" | "err" | "missing" (server báo thiếu khối, [missing] liệt kê chỉ số). */
class FinishResult(val state: String, val id: String?, val message: String?, val missing: List<Int> = emptyList())

/** Phần mạng mà [MediaUploader] cần; tách ra để thử logic chia khối/nối lại mà không cần server. */
interface UploadTransport {
    suspend fun uploadStatus(key: String): UploadStatus
    suspend fun uploadPart(kind: AttKind, key: String, index: Int, count: Int, bytes: ByteArray)
    /** Tin thoại: một lần gửi trọn (server nhận tối đa 25 MB), trả voiceId. */
    suspend fun uploadVoice(bytes: ByteArray, mime: String, durationSec: Int): String
    suspend fun uploadFinish(key: String, count: Int, kind: AttKind, name: String, mime: String, durationSec: Int): FinishResult
}

const val MAX_VOICE_BYTES = 25L * 1024 * 1024

/**
 * Upload chia khối, nối lại được. `uploadKey` cố định cho mỗi tệp nên sau khi rớt mạng / tắt app:
 *  1. hỏi server khối nào đã có (đúng kích cỡ) và chỉ gửi khối còn thiếu;
 *  2. gọi finish (idempotent) rồi đợi server ghép xong;
 *  3. trả id để gắn vào tin.
 * Lỗi mạng ném [org.dzaycrazy.zfamily.next.domain.NetworkError] (người gọi hẹn lại); lỗi chắc chắn không qua được ném [HttpError] 4xx.
 */
class MediaUploader(
    private val t: UploadTransport,
    private val partSize: Int = 8 * 1024 * 1024,
    private val pollMs: Long = 1_000,
    private val pollMaxMs: Long = 10 * 60_000,
) {
    /** [onProgress] nhận số byte đã lên server (gồm cả khối đã có từ lần trước). */
    suspend fun upload(m: LocalMedia, onProgress: (sent: Long, total: Long) -> Unit = { _, _ -> }): String {
        val f = File(m.path)
        if (!f.isFile) throw HttpError(422, "Tệp không còn trên máy")
        val total = f.length()
        if (total <= 0) throw HttpError(422, "Tệp rỗng")
        if (total > MAX_MEDIA_BYTES) throw HttpError(413, "Tệp lớn hơn 1 GB")
        if (m.kind == AttKind.Voice) {
            if (total > MAX_VOICE_BYTES) throw HttpError(413, "Đoạn ghi âm lớn hơn 25 MB")
            val id = t.uploadVoice(f.readBytes(), m.mime, m.durationSec)
            onProgress(total, total)
            return id
        }
        val n = ((total + partSize - 1) / partSize).toInt()
        fun expected(i: Int): Long = minOf(partSize.toLong(), total - i.toLong() * partSize)

        val st = t.uploadStatus(m.uploadKey)
        when (st.jobState) {
            "done" -> st.jobId?.let { onProgress(total, total); return it }
            "err" -> throw HttpError(422, st.jobMessage ?: "Server không nhận được tệp")
            "run" -> { onProgress(total, total); return await(m) }
        }

        var have = (0 until n).filter { st.parts[it] == expected(it) }.toMutableSet()
        onProgress(have.sumOf { expected(it) }, total)
        var round = 0
        while (true) {
            sendParts(m, f, n, total, have, ::expected, onProgress)
            val r = t.uploadFinish(m.uploadKey, n, m.kind, m.name, m.mime, m.durationSec)
            when (r.state) {
                "done" -> return r.id ?: throw HttpError(502, "Server không trả id")
                "run" -> return await(m)
                "err" -> throw HttpError(422, r.message ?: "Server không nhận được tệp")
                "missing" -> {
                    if (++round >= 3) throw HttpError(502, r.message ?: "Thiếu khối sau nhiều lần gửi")
                    have = have.filter { it !in r.missing }.toMutableSet()
                }
                else -> throw HttpError(502, "Trạng thái lạ: ${r.state}")
            }
        }
    }

    private suspend fun sendParts(
        m: LocalMedia, f: File, n: Int, total: Long, have: MutableSet<Int>,
        expected: (Int) -> Long, onProgress: (Long, Long) -> Unit,
    ) {
        RandomAccessFile(f, "r").use { raf ->
            for (i in 0 until n) {
                if (i in have) continue
                val len = expected(i).toInt()
                val buf = ByteArray(len)
                raf.seek(i.toLong() * partSize)
                raf.readFully(buf) // tệp bị cắt giữa chừng → EOFException (IOException): người gọi coi là lỗi tạm, lần sau kích cỡ khác sẽ báo rõ
                t.uploadPart(m.kind, m.uploadKey, i, n, buf)
                have.add(i)
                onProgress(have.sumOf { expected(it) }, total)
            }
        }
    }

    private suspend fun await(m: LocalMedia): String {
        var waited = 0L
        while (true) {
            val s = t.uploadStatus(m.uploadKey)
            when (s.jobState) {
                "done" -> return s.jobId ?: throw HttpError(502, "Server không trả id")
                "err" -> throw HttpError(422, s.jobMessage ?: "Server không nhận được tệp")
                null -> throw HttpError(504, "Server quên lượt ghép, sẽ gửi lại")
            }
            if (waited >= pollMaxMs) throw HttpError(504, "Server ghép tệp quá lâu, sẽ thử lại")
            delay(pollMs); waited += pollMs
        }
    }
}
