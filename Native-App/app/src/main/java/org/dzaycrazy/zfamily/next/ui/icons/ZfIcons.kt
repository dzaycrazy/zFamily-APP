// TỆP SINH TỰ ĐỘNG bởi tools/gen-android-icons.py từ bộ icon của web (Server-Icon). Đừng sửa tay: thêm icon ở danh sách ICONS của công cụ.
package org.dzaycrazy.zfamily.next.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Icon giống web (Lucide + icon đặc riêng). Màu đặt khi vẽ: `Icon(ZfIcons.Home, null, tint = ...)`. Hệ toạ độ 24x24 như web. */
object ZfIcons {
    /** symbol: i-nav-home */
    val Home: ImageVector by lazy { stroke("Home", 2f, "M12 3.2 20.2 9.6a1.2 1.2 0 0 1 .5 1V19a2 2 0 0 1-2 2H5.3a2 2 0 0 1-2-2v-8.4a1.2 1.2 0 0 1 .5-1z", "M9 16.2h6") }

    /** symbol: i-nav-home-f */
    val HomeFilled: ImageVector by lazy { solid("HomeFilled", true, "M11.1 2.5a1.5 1.5 0 0 1 1.8 0l8.1 6.3a1.9 1.9 0 0 1 .7 1.5V19a2.5 2.5 0 0 1-2.5 2.5H4.8A2.5 2.5 0 0 1 2.3 19v-8.7a1.9 1.9 0 0 1 .7-1.5z M9.5 15.2a1 1 0 0 0 0 2h5a1 1 0 0 0 0-2z") }

    /** lucide: zf-chat */
    val Chat: ImageVector by lazy { stroke("Chat", 1.8f, "M12 3.1a8.9 8.9 0 1 1-4.3 16.7L3.3 21.1l1.3-4.3A8.9 8.9 0 0 1 12 3.1z", "M7.9 12h.2M11.9 12h.2M15.9 12h.2") }

    /** symbol: i-chat-f */
    val ChatFilled: ImageVector by lazy { solid("ChatFilled", true, "M12 2.2a9.8 9.8 0 1 1-4.7 18.4l-3.9 1.2a.9.9 0 0 1-1.2-1.1l1.2-3.9A9.8 9.8 0 0 1 12 2.2z M6.65 12a1.35 1.35 0 1 0 2.7 0a1.35 1.35 0 1 0-2.7 0z M10.65 12a1.35 1.35 0 1 0 2.7 0a1.35 1.35 0 1 0-2.7 0z M14.65 12a1.35 1.35 0 1 0 2.7 0a1.35 1.35 0 1 0-2.7 0z") }

    /** symbol: i-nav-search */
    val Search: ImageVector by lazy { stroke("Search", 2f, "M3.8 11a7.2 7.2 0 1 0 14.4 0a7.2 7.2 0 1 0 -14.4 0z", "m20.6 20.6-4.4-4.4") }

    /** symbol: i-nav-search-f */
    val SearchFilled: ImageVector by lazy { stroke("SearchFilled", 3.2f, "M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0z", "m20.4 20.4-4.4-4.4") }

    /** symbol: i-nav-user */
    val User: ImageVector by lazy { stroke("User", 2f, "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0z", "M9 10a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M7 20.66V19a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v1.66") }

    /** symbol: i-nav-user-f */
    val UserFilled: ImageVector by lazy { solid("UserFilled", true, "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z M12 7a3 3 0 1 1 0 6 3 3 0 0 1 0-6z M7 19.2V18a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v1.2z") }

    /** lucide: settings */
    val Settings: ImageVector by lazy { stroke("Settings", 2f, "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z") }

    /** symbol: i-settings-f */
    val SettingsFilled: ImageVector by lazy { solid("SettingsFilled", true, "M12.46 4.71 L13.50 2.52 L15.11 2.92 L15.00 5.35 L17.48 7.17 L19.77 6.36 L20.62 7.78 L18.83 9.42 L19.29 12.46 L21.48 13.50 L21.08 15.11 L18.65 15.00 L16.83 17.48 L17.64 19.77 L16.22 20.62 L14.58 18.83 L11.54 19.29 L10.50 21.48 L8.89 21.08 L9.00 18.65 L6.52 16.83 L4.23 17.64 L3.38 16.22 L5.17 14.58 L4.71 11.54 L2.52 10.50 L2.92 8.89 L5.35 9.00 L7.17 6.52 L6.36 4.23 L7.78 3.38 L9.42 5.17Z M15.10 12.00a3.10 3.10 0 1 0 6.20 0a3.10 3.10 0 1 0 -6.20 0z") }

    /** lucide: search */
    val SearchLine: ImageVector by lazy { stroke("SearchLine", 2f, "m21 21-4.34-4.34", "M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0z") }

    /** lucide: plus */
    val Plus: ImageVector by lazy { stroke("Plus", 2f, "M5 12h14", "M12 5v14") }

    /** lucide: bell */
    val Bell: ImageVector by lazy { stroke("Bell", 2f, "M10.268 21a2 2 0 0 0 3.464 0", "M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326") }

    /** lucide: image */
    val Image: ImageVector by lazy { stroke("Image", 2f, "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z", "M7 9a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z", "m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21") }

    /** symbol: i-send-f */
    val SendFilled: ImageVector by lazy { solid("SendFilled", false, "M4.700 3.500 20.900 10.400c1.350.600 1.350 2.600 0 3.200L4.700 20.500c-1.200.500-2.400-.650-2-1.850L4.400 13.900c.150-.450.550-.750 1-.800L12 12.750c1 0 1-1.500 0-1.500L5.400 10.900c-.450-.050-.850-.350-1-.800L2.700 5.350c-.400-1.200.800-2.350 2-1.850z") }

    /** lucide: arrow-right */
    val ArrowRight: ImageVector by lazy { stroke("ArrowRight", 2f, "M5 12h14", "m12 5 7 7-7 7") }

    /** lucide: arrow-up-right */
    val ArrowUpRight: ImageVector by lazy { stroke("ArrowUpRight", 2f, "M7 7h10v10", "M7 17 17 7") }

    /** lucide: qr-code */
    val QrCode: ImageVector by lazy { stroke("QrCode", 2f, "M4 3h3a1 1 0 0 1 1 1v3a1 1 0 0 1 -1 1h-3a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1z", "M17 3h3a1 1 0 0 1 1 1v3a1 1 0 0 1 -1 1h-3a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1z", "M4 16h3a1 1 0 0 1 1 1v3a1 1 0 0 1 -1 1h-3a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1z", "M21 16h-3a2 2 0 0 0-2 2v3", "M21 21v.01", "M12 7v3a2 2 0 0 1-2 2H7", "M3 12h.01", "M12 3h.01", "M12 16v.01", "M16 12h1", "M21 12v.01", "M12 21v-1") }

    /** lucide: shield-check */
    val ShieldCheck: ImageVector by lazy { stroke("ShieldCheck", 2f, "M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z", "m9 12 2 2 4-4") }

    /** lucide: lock */
    val Lock: ImageVector by lazy { stroke("Lock", 2f, "M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-7a2 2 0 0 1 2 -2z", "M7 11V7a5 5 0 0 1 10 0v4") }

    /** lucide: eye-off */
    val EyeOff: ImageVector by lazy { stroke("EyeOff", 2f, "M10.733 5.076a10.744 10.744 0 0 1 11.205 6.575 1 1 0 0 1 0 .696 10.747 10.747 0 0 1-1.444 2.49", "M14.084 14.158a3 3 0 0 1-4.242-4.242", "M17.479 17.499a10.75 10.75 0 0 1-15.417-5.151 1 1 0 0 1 0-.696 10.75 10.75 0 0 1 4.446-5.143", "m2 2 20 20") }

    /** lucide: slash */
    val Slash: ImageVector by lazy { stroke("Slash", 2f, "M22 2 2 22") }

    /** lucide: phone */
    val Phone: ImageVector by lazy { stroke("Phone", 2f, "M13.832 16.568a1 1 0 0 0 1.213-.303l.355-.465A2 2 0 0 1 17 15h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2A18 18 0 0 1 2 4a2 2 0 0 1 2-2h3a2 2 0 0 1 2 2v3a2 2 0 0 1-.8 1.6l-.468.351a1 1 0 0 0-.292 1.233 14 14 0 0 0 6.392 6.384") }

    /** lucide: hard-drive */
    val HardDrive: ImageVector by lazy { stroke("HardDrive", 2f, "M10 16h.01", "M2.212 11.577a2 2 0 0 0-.212.896V18a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-5.527a2 2 0 0 0-.212-.896L18.55 5.11A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z", "M21.946 12.013H2.054", "M6 16h.01") }

    /** lucide: archive */
    val Archive: ImageVector by lazy { stroke("Archive", 2f, "M3 3h18a1 1 0 0 1 1 1v3a1 1 0 0 1 -1 1h-18a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1z", "M4 8v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8", "M10 12h4") }

    /** lucide: code */
    val Code: ImageVector by lazy { stroke("Code", 2f, "m16 18 6-6-6-6", "m8 6-6 6 6 6") }

    /** lucide: palette */
    val Palette: ImageVector by lazy { mixed("Palette", 2f, listOf("M12 22a1 1 0 0 1 0-20 10 9 0 0 1 10 9 5 5 0 0 1-5 5h-2.25a1.75 1.75 0 0 0-1.4 2.8l.3.4a1.75 1.75 0 0 1-1.4 2.8z"), listOf("M13 6.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0z", "M17 10.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0z", "M6 12.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0z", "M8 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0z")) }

    /** lucide: smartphone */
    val Smartphone: ImageVector by lazy { stroke("Smartphone", 2f, "M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-16a2 2 0 0 1 2 -2z", "M12 18h.01") }

    /** lucide: type */
    val Type: ImageVector by lazy { stroke("Type", 2f, "M12 4v16", "M4 7V5a1 1 0 0 1 1-1h14a1 1 0 0 1 1 1v2", "M9 20h6") }

    /** lucide: a-large-small */
    val TextSize: ImageVector by lazy { stroke("TextSize", 2f, "m15 16 2.536-7.328a1.02 1.02 1 0 1 1.928 0L22 16", "M15.697 14h5.606", "m2 16 4.039-9.69a.5.5 0 0 1 .923 0L11 16", "M3.304 13h6.392") }

    /** lucide: languages */
    val Languages: ImageVector by lazy { stroke("Languages", 2f, "m5 8 6 6", "m4 14 6-6 2-3", "M2 5h12", "M7 2h1", "m22 22-5-10-5 10", "M14 18h6") }

    /** lucide: info */
    val Info: ImageVector by lazy { stroke("Info", 2f, "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0z", "M12 16v-4", "M12 8h.01") }

    /** lucide: mail */
    val Mail: ImageVector by lazy { stroke("Mail", 2f, "m22 7-8.991 5.727a2 2 0 0 1-2.009 0L2 7", "M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2z") }

    /** lucide: chevron-left */
    val ChevronLeft: ImageVector by lazy { stroke("ChevronLeft", 2f, "m15 18-6-6 6-6") }

    /** lucide: video */
    val Video: ImageVector by lazy { stroke("Video", 2f, "m16 13 5.223 3.482a.5.5 0 0 0 .777-.416V7.87a.5.5 0 0 0-.752-.432L16 10.5", "M4 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2z") }

    /** lucide: ellipsis */
    val Ellipsis: ImageVector by lazy { stroke("Ellipsis", 2f, "M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "M18 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "M4 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z") }

    /** lucide: mic */
    val Mic: ImageVector by lazy { stroke("Mic", 2f, "M12 19v3", "M19 10v2a7 7 0 0 1-14 0v-2", "M12 2h0a3 3 0 0 1 3 3v7a3 3 0 0 1 -3 3h0a3 3 0 0 1 -3 -3v-7a3 3 0 0 1 3 -3z") }

    /** lucide: camera */
    val Camera: ImageVector by lazy { stroke("Camera", 2f, "M13.997 4a2 2 0 0 1 1.76 1.05l.486.9A2 2 0 0 0 18.003 7H20a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2h1.997a2 2 0 0 0 1.759-1.048l.489-.904A2 2 0 0 1 10.004 4z", "M9 13a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z") }

    /** lucide: file */
    val File: ImageVector by lazy { stroke("File", 2f, "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z", "M14 2v5a1 1 0 0 0 1 1h5") }

    /** lucide: x */
    val Close: ImageVector by lazy { stroke("Close", 2f, "M18 6 6 18", "m6 6 12 12") }

    /** lucide: zf-pin */
    val MapPin: ImageVector by lazy { stroke("MapPin", 1.8f, "M12 21.4c-.3 0-.6-.1-.82-.32C8.400 18.4 4.8 14.4 4.8 9.9a7.2 7.2 0 0 1 14.4 0c0 4.5-3.6 8.5-6.38 11.18-.22.22-.52.32-.82.32z", "M12 7.2a2.7 2.7 0 1 1 0 5.4 2.7 2.7 0 0 1 0-5.4z") }

    /** presence: online */
    val StatusOnline: ImageVector by lazy { layers("StatusOnline", 0xFF23A55A, Layer("M7 3.5h10a4 4 0 0 1 4 4V13a4 4 0 0 1-4 4h-5.2l-3.6 3.2Q7 21.2 7 19.7V17A4 4 0 0 1 3 13V7.5a4 4 0 0 1 4-4zM8.2 10.2a1.15 1.15 0 1 0 2.3 0 1.15 1.15 0 1 0-2.3 0zM12 10.2a1.15 1.15 0 1 0 2.3 0 1.15 1.15 0 1 0-2.3 0zM15.8 10.2a1.15 1.15 0 1 0 2.3 0 1.15 1.15 0 1 0-2.3 0z", true, true, 1.2f)) }

    /** presence: busy */
    val StatusBusy: ImageVector by lazy { layers("StatusBusy", 0xFFF0B232, Layer("M12 2.5a9.5 9.5 0 1 0 0 19 9.5 9.5 0 0 0 0-19zM11 6.6h2v5.2l3.1 1.8-1 1.7-4.1-2.4z", true, true, 0f)) }

    /** presence: dnd */
    val StatusDnd: ImageVector by lazy { layers("StatusDnd", 0xFFF23F43, Layer("M6.0 9.0L6.0 12.2L5.9 12.8L5.8 13.3L5.5 13.8L5.2 14.3L4.2 15.5L4.0 16.0L4.0 16.4L4.2 16.9L4.5 17.2L5.0 17.3L14.3 17.3z", true, false, 1f), Layer("M12.0 2.8L11.0 2.9L10.0 3.1L9.2 3.5L8.4 3.9L7.7 4.5L7.6 4.6L19.8 16.9L19.8 16.9L20.0 16.4L20.0 16.0L19.8 15.5L18.8 14.3L18.5 13.8L18.2 13.3L18.1 12.8L18.0 12.2L18.0 8.9L17.9 7.9L17.7 6.9L17.4 6.0L16.9 5.2L16.3 4.5L15.6 3.9L14.8 3.5L14.0 3.1L13.0 2.9z", true, false, 1f), Layer("M9.7 18.9h4.6a2.3 2.3 0 0 1-4.6 0z", true, false, 1f), Layer("M4 4L20 20", false, false, 2.2f)) }

    /** presence: offline */
    val StatusOffline: ImageVector by lazy { layers("StatusOffline", 0xFF949BA4, Layer("M12 3v8.4", false, false, 2.6f), Layer("M7.4 6.4a8 8 0 1 0 9.2 0", false, false, 2.6f)) }

    private fun stroke(name: String, width: Float, vararg d: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            for (p in d) {
                addPath(
                    PathParser().parsePathString(p).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    /** Nét + vài chấm đặc (Lucide vẽ chấm bằng circle fill="currentColor"). */
    private fun mixed(name: String, width: Float, lines: List<String>, dots: List<String>): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            for (p in lines) {
                addPath(
                    PathParser().parsePathString(p).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
            for (p in dots) {
                addPath(
                    PathParser().parsePathString(p).toNodes(), fill = SolidColor(Color.Black), stroke = SolidColor(Color.Black), strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private class Layer(val d: String, val fill: Boolean, val evenOdd: Boolean, val width: Float)

    /** Icon trạng thái: nhiều lớp tô/nét, màu nằm sẵn trong icon như web (vẽ bằng Image hoặc tint Color.Unspecified). */
    private fun layers(name: String, argb: Long, vararg parts: Layer): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            val color = SolidColor(Color(argb))
            for (l in parts) {
                addPath(
                    PathParser().parsePathString(l.d).toNodes(), fill = if (l.fill) color else null,
                    pathFillType = if (l.evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
                    stroke = if (l.width > 0f) color else null, strokeLineWidth = l.width,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private fun solid(name: String, evenOdd: Boolean, vararg d: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            for (p in d) {
                addPath(
                    PathParser().parsePathString(p).toNodes(), fill = SolidColor(Color.Black),
                    pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
                )
            }
        }.build()
}
