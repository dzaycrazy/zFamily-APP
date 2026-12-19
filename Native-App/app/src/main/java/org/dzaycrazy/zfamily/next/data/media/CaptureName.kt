package org.dzaycrazy.zfamily.next.data.media

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Tên tệp cho ảnh/video chụp bằng máy ảnh hệ thống và luật dọn tệp tạm. Thuần Kotlin, không phụ thuộc Android. */
object CaptureName {
    const val STALE_MS = 6L * 60 * 60 * 1000
    private val FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS")

    /** IMG_20261218_093015_123.jpg hoặc VID_....mp4; tên này cũng là tên hiển thị khi chép vào bản nháp. */
    fun of(video: Boolean, epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        (if (video) "VID_" else "IMG_") + FMT.format(Instant.ofEpochMilli(epochMs).atZone(zone)) + (if (video) ".mp4" else ".jpg")

    /** Tệp tạm bị bỏ quên (huỷ chụp, app chết giữa chừng) đã quá [maxAgeMs] thì xoá được. */
    fun isStale(lastModified: Long, now: Long, maxAgeMs: Long = STALE_MS): Boolean = now - lastModified > maxAgeMs
}
