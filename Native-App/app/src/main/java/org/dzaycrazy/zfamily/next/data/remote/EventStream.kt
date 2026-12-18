package org.dzaycrazy.zfamily.next.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import uniffi.zf_uniffi.SseParser
import uniffi.zf_uniffi.backoffDelayMs
import java.io.IOException

sealed interface StreamItem {
    /** Vừa nối (lần đầu hoặc nối lại): có thể đã lỡ sự kiện, SSE không phát lại. */
    data object Connected : StreamItem
    data class Data(val json: String) : StreamItem
    data object Disconnected : StreamItem
    /** 401: hết phiên, dừng hẳn. */
    data object AuthLost : StreamItem
}

/**
 * SSE `GET /api/chat/stream` (server không có WebSocket). Phân khung do lõi Rust (`SseParser`) làm;
 * Kotlin chỉ đọc byte và nối lại có lùi dần. `client` phải có readTimeout 40 s (server gửi nhịp mỗi 15 s).
 */
class EventStream(private val client: OkHttpClient, baseUrl: String, private val installId: String) {
    private val base = baseUrl.trimEnd('/')

    fun items(): Flow<StreamItem> = flow {
        var attempt = 0
        while (true) {
            val call = client.newCall(
                Request.Builder().url("$base/api/chat/stream?tab=android-$installId").header("Accept", "text/event-stream").build(),
            )
            val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
            try {
                val resp = withContext(Dispatchers.IO) { call.execute() }
                resp.use { r ->
                    if (r.code == 401) { emit(StreamItem.AuthLost); return@flow }
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                    emit(StreamItem.Connected)
                    attempt = 0
                    val parser = SseParser()
                    val src = r.body!!.source()
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = withContext(Dispatchers.IO) { src.read(buf) }
                        if (n < 0) break
                        for (d in parser.feed(buf.copyOf(n))) emit(StreamItem.Data(d))
                    }
                }
            } catch (_: IOException) {
                // rớt mạng / quá 40 giây im lặng / server đóng: nối lại bên dưới
            } finally {
                handle?.dispose()
            }
            emit(StreamItem.Disconnected)
            delay(backoffDelayMs(attempt.toUInt(), System.nanoTime().toULong()).toLong())
            attempt++
        }
    }
}
