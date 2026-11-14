# Patch máy chủ — cho app native qua Turnstile

Web có ô Cloudflare Turnstile ở đăng nhập; app native không vẽ được ô đó nên `POST /api/login` sẽ bị 403 `captchaRequired`
nếu máy chủ đang bật Turnstile (có cả `TURNSTILE_SITE_KEY` + `TURNSTILE_SECRET_KEY`). Nếu máy chủ tắt Turnstile thì **không cần patch**.

## Cài
1. Chép `server-patch/turnstile.js` đè `Server/Login/turnstile.js` (hoặc từ thư mục gốc server: `patch -p1 < server-patch/turnstile-app-key.diff`).
   Bản này sinh từ đúng `Server/Login/turnstile.js` của zfamily-v49_74; chỉ thêm 1 hàm `appKeyOk()` + 1 dòng trong `gate()`.
2. Đặt biến môi trường (`.env`) một chuỗi ngẫu nhiên ≥ 16 ký tự, ví dụ: `ZF_APP_KEY=$(openssl rand -hex 24)`.
3. Cùng giá trị đó:
   - GitHub → Settings → Secrets → Actions → `ZF_APP_KEY` (CI nhúng vào APK lúc build), hoặc
   - build tay: `ZF_APP_KEY=... cargo apk build --release --lib`.
4. Khởi động lại server.

## Thật lòng về mức an toàn
- Khoá nằm trong APK → ai bóc APK ra đều lấy được. Nó chỉ thay ô captcha, **không** thay mật khẩu.
- Giới hạn thử sai theo IP / theo tài khoản trong `login.js` vẫn áp dụng cho request có khoá.
- Lộ khoá → đổi `ZF_APP_KEY` ở server + build lại app (khoá cũ ngừng có tác dụng ngay khi server khởi động lại).
- Không đặt `ZF_APP_KEY` (hoặc < 16 ký tự) → patch tự tắt, hành vi y như cũ.
