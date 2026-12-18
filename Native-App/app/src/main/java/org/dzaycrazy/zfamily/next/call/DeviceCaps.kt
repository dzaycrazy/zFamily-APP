package org.dzaycrazy.zfamily.next.call

import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.net.ConnectivityManager
import android.os.Build
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import uniffi.zf_uniffi.CallCaps
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Đọc khả năng và tình trạng máy để lõi Rust (`QualityController`) chọn trần độ phân giải:
 * bộ mã hoá phần cứng, độ phân giải camera, tiết kiệm pin, quá nhiệt, mạng tính cước.
 * Phần này phụ thuộc Android nên không có test JVM; cần thử trên máy thật.
 */
@Singleton
class DeviceCaps @Inject constructor(@ApplicationContext private val ctx: Context) {
    private val ladder = intArrayOf(2160, 1440, 1080, 720, 540, 360, 180)

    /** Chiều cao lớn nhất mà bộ mã hoá phần cứng (H.264/VP8/VP9/AV1) gửi được; bộ mã hoá phần mềm chỉ tính tới 720. */
    fun maxEncodeHeight(): Int {
        var hw = 0
        var any = false
        val types = setOf("video/avc", "video/x-vnd.on2.vp8", "video/x-vnd.on2.vp9", "video/av01")
        for (info in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
            if (!info.isEncoder) continue
            for (t in info.supportedTypes) {
                if (t.lowercase() !in types) continue
                val caps = runCatching { info.getCapabilitiesForType(t).videoCapabilities }.getOrNull() ?: continue
                any = true
                if (!isHardware(info)) continue
                for (h in ladder) {
                    val w = h * 16 / 9
                    if (caps.isSizeSupported(w, h) && caps.supportedHeights.contains(h)) { hw = maxOf(hw, h); break }
                }
            }
        }
        return when {
            hw > 0 -> maxOf(hw, 720)
            any -> 720
            else -> 360
        }
    }

    private fun isHardware(i: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) i.isHardwareAccelerated
        else !(i.name.startsWith("OMX.google.") || i.name.startsWith("c2.android.") || i.name.contains(".sw."))

    /** Chiều cao lớn nhất camera trả ra ở khung 16:9; không có khung 16:9 thì lấy cạnh ngắn lớn nhất. */
    fun maxCameraHeight(front: Boolean): Int {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val want = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == want } ?: return 720
        val sizes = cm.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(SurfaceTexture::class.java).orEmpty()
        val wide = sizes.filter { it.width.toDouble() / it.height in 1.70..1.80 }.maxOfOrNull { it.height }
        return wide ?: sizes.maxOfOrNull { minOf(it.width, it.height) } ?: 720
    }

    fun batterySaver(): Boolean = (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode

    fun thermalThrottled(): Boolean =
        Build.VERSION.SDK_INT >= 29 &&
            (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE

    fun metered(): Boolean = (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered

    fun snapshot(front: Boolean) = CallCaps(
        maxEncodeHeight = maxEncodeHeight().toUInt(),
        maxCameraHeight = maxCameraHeight(front).toUInt(),
        batterySaver = batterySaver(),
        thermalThrottled = thermalThrottled(),
        metered = metered(),
    )
}
