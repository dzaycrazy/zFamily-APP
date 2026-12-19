package org.dzaycrazy.zfamily.next.domain

import org.dzaycrazy.zfamily.next.domain.model.Device
import org.dzaycrazy.zfamily.next.domain.model.DeviceText
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceTextTest {
    private fun dev(
        current: Boolean = false, app: Boolean = true, model: String = "Pixel 8", os: String = "Android 15", run: String = "zFamily app",
        ip: String = "1.2.3.4", place: String = "Hà Nội", idleMs: Long = 0,
    ) = Device("0123456789abcdef", current, app, model, os, run, ip, place, idleMs)

    @Test fun titleFallsBackToRunThenUnknown() {
        assertEquals("Pixel 8", DeviceText.title(dev()))
        assertEquals("Chrome", DeviceText.title(dev(model = "", run = "Chrome", app = false)))
        assertEquals("Thiết bị không rõ", DeviceText.title(dev(model = "", run = "")))
    }

    @Test fun detailForAppAndBrowser() {
        assertEquals("Ứng dụng · Android 15", DeviceText.detail(dev()))
        assertEquals("Chrome · Android 14", DeviceText.detail(dev(app = false, run = "Chrome", os = "Android 14")))
        assertEquals("Trình duyệt", DeviceText.detail(dev(app = false, run = "", os = "")))
        assertEquals("Ứng dụng", DeviceText.detail(dev(os = "")))
    }

    @Test fun whereSkipsEmptyParts() {
        assertEquals("Hà Nội · 1.2.3.4", DeviceText.where(dev()))
        assertEquals("1.2.3.4", DeviceText.where(dev(place = "")))
        assertEquals("", DeviceText.where(dev(place = "", ip = "")))
    }

    @Test fun placeJoinsCityAndStateOrFallsBackToCountry() {
        assertEquals("Hà Nội", DeviceText.place("Hà Nội", "Hà Nội", "VN"))
        assertEquals("Thủ Đức, Hồ Chí Minh", DeviceText.place("Thủ Đức", "Hồ Chí Minh", "VN"))
        assertEquals("Hồ Chí Minh", DeviceText.place("", "Hồ Chí Minh", "VN"))
        assertEquals("VN", DeviceText.place("", "", " VN "))
        assertEquals("", DeviceText.place("", "", ""))
    }

    @Test fun agoBuckets() {
        assertEquals("vừa xong", DeviceText.ago(0))
        assertEquals("vừa xong", DeviceText.ago(59_999))
        assertEquals("1 phút trước", DeviceText.ago(60_000))
        assertEquals("59 phút trước", DeviceText.ago(59 * 60_000L))
        assertEquals("1 giờ trước", DeviceText.ago(60 * 60_000L))
        assertEquals("23 giờ trước", DeviceText.ago(23 * 3_600_000L))
        assertEquals("1 ngày trước", DeviceText.ago(24 * 3_600_000L))
        assertEquals("29 ngày trước", DeviceText.ago(29 * 86_400_000L))
        assertEquals("1 tháng trước", DeviceText.ago(30 * 86_400_000L))
        assertEquals("3 tháng trước", DeviceText.ago(95 * 86_400_000L))
        assertEquals("vừa xong", DeviceText.ago(-5))
    }

    @Test fun lastSeenLine() {
        assertEquals("Đang dùng", DeviceText.lastSeen(dev(current = true, idleMs = 999_999)))
        assertEquals("Hoạt động 5 phút trước", DeviceText.lastSeen(dev(idleMs = 5 * 60_000L)))
        assertEquals("", DeviceText.lastSeen(dev(idleMs = -1)))
    }
}
