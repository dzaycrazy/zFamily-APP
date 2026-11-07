package org.dzaycrazy.zfamily;

/**
 * Nơi DUY NHẤT trong mã Java biết "nhà" của app là máy chủ nào.
 * Địa chỉ không nằm thẳng ra trong file dưới dạng chữ đọc được — bị cắt thành 3 khối, mỗi khối
 * XOR với 1 khoá riêng, phần "https" thì đảo ngược + lệch 1 mã ASCII — rồi ráp lại lúc chạy, có
 * thêm 1 cặp mảng mồi (D9X/K9X) không dùng tới chỉ để ai đọc code bị rối thêm.
 * Ai mở file .smali ra bằng apktool/jadx hoặc chạy "strings" lên APK sẽ KHÔNG thấy chữ
 * "linecess.dzaycrazy.dpdns.org" nằm sẵn ở đâu cả — phải tự đọc hiểu đúng logic bên dưới mới
 * ráp lại được. Đây là obfuscation (làm rối), không phải mã hoá có khoá bí mật thật — xem phần
 * "GIỚI HẠN" ở cuối file.
 *
 * Dùng ở MainActivity.isTrustedOrigin(): chỉ cho WebView gửi cookie phiên đăng nhập kèm theo khi
 * tải tệp NẾU trang đang mở đúng là máy chủ này. Phòng trường hợp ai đó mở gói APK, sửa
 * "server.url" trong capacitor.config.json trỏ sang máy chủ khác rồi cài đè (chữ ký cố định cho
 * phép cài đè — xem README) — khi đó app vẫn mở được nhưng sẽ không tự gửi cookie của m sang máy
 * chủ lạ đó nữa.
 *
 * Đổi máy chủ: ĐỪNG sửa tay các mảng số dưới đây. Sửa "server.url" + "allowNavigation" trong
 * capacitor.config.json như README đã ghi, rồi chạy lại khối "tạo mã" cuối file này (đổi HOST ở
 * đó, chạy bằng `java Endpoint.java` sau khi bỏ comment hàm main tạm thời, hoặc nhờ AI tạo lại) để
 * có bộ mảng mới khớp với địa chỉ mới — khác nhau thì isTrustedOrigin() sẽ luôn trả về false và
 * app sẽ ngừng gửi cookie (vẫn mở trang bình thường, chỉ mất tính năng giữ đăng nhập lúc tải tệp).
 *
 * GIỚI HẠN (nói thật, không phải app không an toàn — chỉ là làm rối có giới hạn của nó):
 *  - capacitor.config.json (server.url / allowNavigation) BẮT BUỘC vẫn phải có địa chỉ thật ở
 *    dạng chữ thường trong file JSON, vì Capacitor đọc file này (từ thư mục assets của APK) TRƯỚC
 *    khi bất kỳ dòng Java nào của app chạy. Bỏ nó đi hoặc giấu bằng Java là không được — thử rồi
 *    vỡ nút back cứng + "thoát app" (Capacitor không nhận app là "native" nữa khi trang không qua
 *    đúng server.url). Ai unzip file .apk ra, mở capacitor.config.json bằng Notepad là thấy ngay.
 *  - android:host trong AndroidManifest.xml (cho mở app qua link) cũng bắt buộc là chữ thường —
 *    Android đọc file đó ở tầng hệ điều hành, trước khi app mở, Java không can thiệp được.
 *  - Ai bắt gói tin mạng (mitmproxy, Wireshark, kể cả chỉ xem log DNS trên điện thoại) đều thấy
 *    tên miền thật ngay khi app chạy, bất kể Java rối cỡ nào — vì app vẫn phải NỐI MẠNG tới đó.
 * Tóm lại: khối này chặn được kiểu "mở APK ra, Ctrl+F tìm chữ linecess, sửa luôn, cài lại dùng
 * tiếp" — không chặn được người có đồ nghề dịch ngược dụng tâm, cũng không giấu được khỏi theo
 * dõi mạng.
 */
final class Endpoint {

    private Endpoint() {}

    // ---- "https": đảo ngược thứ tự + mỗi ký tự lệch thêm 1 mã ASCII ----
    private static final int[] F1 = {116, 113, 117, 117, 105};

    // ---- tên miền: 3 khối, mỗi khối XOR 1 khoá riêng (khoá dài hơn khối cuối — cố ý) ----
    private static final byte[] K2A = {(byte) 0x47, (byte) 0x12, (byte) 0x5a, (byte) 0x08, (byte) 0x6c, (byte) 0x31, (byte) 0x19, (byte) 0x4e, (byte) 0x02, (byte) 0x5d};
    private static final byte[] D2A = {(byte) 0x2b, (byte) 0x7b, (byte) 0x34, (byte) 0x6d, (byte) 0x0f, (byte) 0x54, (byte) 0x6a, (byte) 0x3d, (byte) 0x2c};
    private static final byte[] K2B = {(byte) 0x4e, (byte) 0x6c, (byte) 0x02, (byte) 0x19, (byte) 0x31, (byte) 0x6c, (byte) 0x08, (byte) 0x5a, (byte) 0x12};
    private static final byte[] D2B = {(byte) 0x2a, (byte) 0x16, (byte) 0x63, (byte) 0x60, (byte) 0x52, (byte) 0x1e, (byte) 0x69, (byte) 0x20, (byte) 0x6b};
    private static final byte[] K2C = {(byte) 0x08, (byte) 0x5c, (byte) 0x7e, (byte) 0x6a, (byte) 0x3a, (byte) 0x3f, (byte) 0x29, (byte) 0x75, (byte) 0x18, (byte) 0x6c, (byte) 0x08, (byte) 0x5c};
    private static final byte[] D2C = {(byte) 0x26, (byte) 0x38, (byte) 0x0e, (byte) 0x0e, (byte) 0x54, (byte) 0x4c, (byte) 0x07, (byte) 0x1a, (byte) 0x6a, (byte) 0x0b};

    // ---- mồi: KHÔNG dùng tới ở đâu cả, chỉ để code dài/rối thêm cho ai đọc lướt ----
    private static final byte[] K9X = {(byte) 0x58, (byte) 0x64, (byte) 0x40, (byte) 0x48, (byte) 0x77, (byte) 0x14, (byte) 0x23, (byte) 0x6d};
    private static final byte[] D9X = {(byte) 0x9f, (byte) 0x7c, (byte) 0x6f, (byte) 0x24, (byte) 0x9f, (byte) 0x21, (byte) 0x4d, (byte) 0x6d};

    private static volatile String cachedHost;
    private static volatile String cachedBase;

    private static String unxor(byte[] data, byte[] key) {
        char[] out = new char[data.length];
        for (int i = 0; i < data.length; i++) {
            out[i] = (char) ((data[i] ^ key[i % key.length]) & 0xFF);
        }
        return new String(out);
    }

    private static String scheme() {
        char[] out = new char[F1.length];
        for (int i = 0; i < F1.length; i++) {
            out[i] = (char) (F1[F1.length - 1 - i] - 1);
        }
        return new String(out); // "https"
    }

    /** Tên miền thật, ráp lúc chạy từ 3 khối — không nằm nguyên chuỗi ở đâu trong file .class/.smali. */
    static String host() {
        String h = cachedHost;
        if (h == null) {
            h = unxor(D2A, K2A) + unxor(D2B, K2B) + unxor(D2C, K2C);
            cachedHost = h;
        }
        return h;
    }

    /** "https://ten-mien-that" — dùng để so khớp gốc (origin) trang đang mở trong WebView. */
    static String base() {
        String b = cachedBase;
        if (b == null) {
            b = scheme() + "://" + host();
            cachedBase = b;
        }
        return b;
    }
}
