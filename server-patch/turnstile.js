"use strict";
// ═══ TURNSTILE — ô "Xác minh bạn không phải là robot" của Cloudflare (Login + Register) ═══════════
// Phía SERVER của Turnstile. Phía trình duyệt nằm ở Server/Login/public/turnstile.js (vẽ widget + giữ token).
//
// .env cần có (lấy ở Cloudflare Dashboard → Turnstile → Add widget → hostname dzaycrazy.dpdns.org):
//   TURNSTILE_SITE_KEY=...     (khoá CÔNG KHAI — nhúng vào trang)
//   TURNSTILE_SECRET_KEY=...   (khoá BÍ MẬT — chỉ server dùng, KHÔNG đưa ra client)
// Thiếu 1 trong 2 khoá → Turnstile TỰ TẮT (không hiện ô, không chặn ai) — để bản chưa cấu hình khoá không khoá luôn cả trang đăng nhập.
//
// Dùng ở: login.js (POST /api/login) và Server/Auth/auth.js (POST /api/register) qua gate(req, res, token).
// Token chỉ dùng được 1 LẦN → client phải reset widget sau mỗi lần gửi (xem login-form.js / register-form.js).
const https = require("https");
const crypto = require("crypto");

const VERIFY_HOST = "challenges.cloudflare.com";
const VERIFY_PATH = "/turnstile/v0/siteverify";
const TIMEOUT_MS = 8000;
const TOKEN_MAX = 2048; // Cloudflare: token tối đa 2048 ký tự

const MSG = {
    captchaRequired: "Vui lòng tick ô xác minh bạn không phải là robot",
    captchaFailed: "Xác minh không thành công — hãy thử lại ô xác minh",
};

function siteKey() { return String(process.env.TURNSTILE_SITE_KEY || "").trim().replace(/[^\w-]/g, ""); }
function secretKey() { return String(process.env.TURNSTILE_SECRET_KEY || "").trim(); }
function enabled() { return !!(siteKey() && secretKey()); }

// zFamily APP (Rust native) không vẽ được ô Cloudflare → cho qua khi header X-ZF-App khớp biến môi trường ZF_APP_KEY.
// Chưa đặt ZF_APP_KEY (hoặc ngắn hơn 16 ký tự) → TẮT hoàn toàn, hành vi y như cũ. So khớp hằng-thời-gian.
// Lưu ý: khoá nằm trong APK nên ai bóc APK ra đều lấy được — nó chỉ bỏ ô captcha; giới hạn thử sai theo IP/tài khoản ở login.js vẫn áp dụng.
function appKeyOk(req) {
    const want = String(process.env.ZF_APP_KEY || "");
    const got = String((req && req.headers && req.headers["x-zf-app"]) || "");
    if (want.length < 16 || got.length !== want.length) return false;
    try { return crypto.timingSafeEqual(Buffer.from(got), Buffer.from(want)); } catch { return false; }
}

// Hỏi Cloudflare token có hợp lệ không. KHÔNG bao giờ reject — lỗi mạng/timeout coi như KHÔNG hợp lệ (fail-closed).
function verify(token, ip) {
    return new Promise(resolve => {
        const form = new URLSearchParams({ secret: secretKey(), response: String(token) });
        if (ip) form.set("remoteip", String(ip));
        const body = form.toString();
        let done = false;
        const finish = v => { if (!done) { done = true; resolve(v); } };
        const rq = https.request({
            host: VERIFY_HOST, path: VERIFY_PATH, method: "POST", timeout: TIMEOUT_MS,
            headers: { "Content-Type": "application/x-www-form-urlencoded", "Content-Length": Buffer.byteLength(body) },
        }, r => {
            let buf = "";
            r.on("data", d => { buf += d; if (buf.length > 16384) rq.destroy(); });
            r.on("error", () => finish(false));
            r.on("close", () => finish(false)); // phản hồi đứt giữa chừng; 'end' luôn chạy TRƯỚC 'close' nên không đè kết quả thật
            r.on("end", () => {
                try {
                    const j = JSON.parse(buf);
                    if (j.success !== true) console.warn(`[Turnstile] ❌ Từ chối: ${(j["error-codes"] || []).join(", ") || "không rõ lý do"}`);
                    finish(j.success === true);
                } catch { finish(false); }
            });
        });
        rq.on("timeout", () => { console.warn("[Turnstile] ⏱️  Cloudflare siteverify quá thời gian"); rq.destroy(); });
        rq.on("error", e => { console.warn("[Turnstile] ⚠️  Không gọi được siteverify:", e.message); finish(false); });
        rq.end(body);
    });
}

// true  = cho đi tiếp (Turnstile tắt, hoặc token hợp lệ)
// false = ĐÃ tự trả 403 JSON { ok:false, code:"captchaRequired"|"captchaFailed" } → nơi gọi chỉ việc `return`
async function gate(req, res, token) {
    if (!enabled()) return true;
    if (appKeyOk(req)) return true; // app native — xem appKeyOk()
    token = typeof token === "string" ? token : "";
    let code = "";
    if (!token || token.length > TOKEN_MAX) code = "captchaRequired";
    else {
        let ip = "";
        try { ip = require("../Security/security").clientIp(req); } catch {} // IP thật của khách (cf-connecting-ip), không phải IP của tunnel
        if (!(await verify(token, ip))) code = "captchaFailed";
    }
    if (!code) return true;
    res.writeHead(403, { "Content-Type": "application/json", "Cache-Control": "no-store" });
    res.end(JSON.stringify({ ok: false, code, message: MSG[code] }));
    return false;
}

module.exports = { enabled, siteKey, gate, verify };
