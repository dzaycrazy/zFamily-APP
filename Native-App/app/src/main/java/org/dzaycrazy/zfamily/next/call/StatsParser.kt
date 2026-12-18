package org.dzaycrazy.zfamily.next.call

/** Số liệu đường truyền một lần lấy mẫu (từ `getStats`). Giá trị không đo được để 0 / false. */
data class LinkStats(
    val rttMs: Int = 0,
    val lossPermille: Int = 0,
    val availOutKbps: Int = 0,
    val cpuLimited: Boolean = false,
    /** Độ phân giải thật đang mã hoá và gửi (outbound-rtp), để hiển thị. */
    val sentWidth: Int = 0,
    val sentHeight: Int = 0,
    val sentFps: Int = 0,
)

/**
 * Rút [LinkStats] từ báo cáo `getStats` đã tách thành bản đồ thuần (id → thuộc tính + "type"), để kiểm bằng test JVM
 * không cần WebRTC. Tên trường theo chuẩn W3C webrtc-stats:
 *  - candidate-pair đã chọn: currentRoundTripTime (giây), availableOutgoingBitrate (bit/s)
 *  - remote-inbound-rtp (video): fractionLost 0..1
 *  - outbound-rtp (video): qualityLimitationReason = "cpu" | "bandwidth" | "other" | "none", frameWidth/Height, framesPerSecond
 */
object StatsParser {
    fun parse(stats: Collection<Map<String, Any?>>): LinkStats {
        var rtt = 0.0
        var avail = 0.0
        var loss = 0.0
        var cpu = false
        var w = 0; var h = 0; var fps = 0.0
        for (s in stats) {
            when (s["type"]) {
                "candidate-pair" -> {
                    val selected = s["nominated"] == true || s["selected"] == true
                    if (s["state"] == "succeeded" && selected) {
                        s.num("currentRoundTripTime")?.let { rtt = it }
                        s.num("availableOutgoingBitrate")?.let { avail = it }
                    }
                }
                "remote-inbound-rtp" -> if (s.isVideo()) s.num("fractionLost")?.let { loss = maxOf(loss, it) }
                "outbound-rtp" -> if (s.isVideo()) {
                    if (s["qualityLimitationReason"] == "cpu") cpu = true
                    w = s.num("frameWidth")?.toInt() ?: w
                    h = s.num("frameHeight")?.toInt() ?: h
                    fps = s.num("framesPerSecond") ?: fps
                }
            }
        }
        return LinkStats(
            rttMs = (rtt * 1000).toInt().coerceAtLeast(0),
            lossPermille = (loss * 1000).toInt().coerceIn(0, 1000),
            availOutKbps = (avail / 1000).toInt().coerceAtLeast(0),
            cpuLimited = cpu,
            sentWidth = w, sentHeight = h, sentFps = fps.toInt(),
        )
    }

    private fun Map<String, Any?>.num(k: String): Double? = (this[k] as? Number)?.toDouble()
    private fun Map<String, Any?>.isVideo() = (this["kind"] ?: this["mediaType"]) == "video"
}
