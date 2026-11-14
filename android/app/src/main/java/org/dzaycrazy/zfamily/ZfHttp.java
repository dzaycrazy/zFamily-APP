package org.dzaycrazy.zfamily;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.HttpsURLConnection;

/** HTTPS tối giản cho màn gọi: CHỈ nói chuyện với máy chủ zFamily (base https), gửi Cookie phiên + X-ZF-App. */
final class ZfHttp {
    private ZfHttp() {}

    /** {status, body} */
    static Object[] request(String base, String cookie, String appKey, String method, String path, String body) throws Exception {
        if (base == null || !base.startsWith("https://")) throw new IllegalArgumentException("base phải là https://");
        if (path == null || !path.startsWith("/api/")) throw new IllegalArgumentException("đường dẫn không hợp lệ");
        URL u = new URL(base.replaceAll("/+$", "") + path);
        HttpsURLConnection c = (HttpsURLConnection) u.openConnection();
        try {
            c.setConnectTimeout(12000);
            c.setReadTimeout(20000);
            c.setRequestMethod(method);
            if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
            if (appKey != null && !appKey.isEmpty()) c.setRequestProperty("X-ZF-App", appKey);
            c.setRequestProperty("Accept", "application/json");
            if (body != null && !body.isEmpty() && !"GET".equals(method)) {
                byte[] b = body.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setFixedLengthStreamingMode(b.length);
                try (OutputStream o = c.getOutputStream()) { o.write(b); }
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = "";
            if (in != null) {
                try (InputStream is = in) {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n, total = 0;
                    while ((n = is.read(buf)) > 0 && total < 2 * 1024 * 1024) { bo.write(buf, 0, n); total += n; }
                    text = bo.toString("UTF-8");
                }
            }
            return new Object[]{code, text};
        } finally {
            c.disconnect();
        }
    }
}
