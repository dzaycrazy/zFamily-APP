#!/usr/bin/env node
// Đối chiếu route API của MÁY CHỦ với route app đang gọi → biết app còn thiếu gì.
//   node tools/route-diff.js <thư-mục-server-đã-giải-nén> [--md]
// Ví dụ: node tools/route-diff.js ../zfamily-v49_93
//
// • Máy chủ: quét server.js + Server/**/*.js, BỎ public/ (code chạy ở trình duyệt), views/, tests.
// • App: quét src/**/*.rs, call-web/src/**/*.ts, android/**/*.{java,kt}, assets/call/*.js.
// • So khớp theo chuỗi sau khi bỏ dấu "/" cuối + bỏ phần ?query. Route có id động (vd. /api/chat/voice/<id>)
//   máy chủ viết dạng regex nên có thể hiện dư/thiếu — coi đây là GỢI Ý, không phải kết luận tuyệt đối.
// • Chỉ dùng Node có sẵn (không cài gói nào) — chạy được ở mọi nơi có node.

const fs = require("fs");
const path = require("path");

const serverDir = process.argv[2];
const asMd = process.argv.includes("--md");
if (!serverDir || !fs.existsSync(serverDir)) {
  console.error("Cách dùng: node tools/route-diff.js <thư-mục-server> [--md]");
  process.exit(1);
}
const appDir = path.resolve(__dirname, "..");

function walk(dir, ok, skipDir, out = []) {
  let ents = [];
  try { ents = fs.readdirSync(dir, { withFileTypes: true }); } catch { return out; }
  for (const e of ents) {
    const p = path.join(dir, e.name);
    if (e.isDirectory()) {
      if (skipDir(e.name)) continue;
      walk(p, ok, skipDir, out);
    } else if (ok(e.name)) out.push(p);
  }
  return out;
}

const RE = /["'`}](\/api\/[A-Za-z0-9_\/:.\-]+)/g; // cả dạng format!("{}/api/login", base)
function routesIn(files) {
  const set = new Set();
  for (const f of files) {
    const txt = fs.readFileSync(f, "utf8");
    let m;
    while ((m = RE.exec(txt))) {
      const r = norm(m[1]);
      if (!/\/ID$/.test(r)) set.add(r); // bỏ chuỗi minh hoạ trong chú thích (…/ID)
    }
  }
  return set;
}
function norm(r) {
  return r.replace(/\?.*$/, "").replace(/:[A-Za-z]+/g, ":id").replace(/\/+$/, "");
}

const serverSkip = (n) => ["public", "views", "node_modules", "Emoji", "Server-Icon", "Zay", "tools", "docs", "Languages"].includes(n);
const sFiles = [path.join(serverDir, "server.js"), path.join(serverDir, "cloudflare-tunnel.js")]
  .filter((f) => fs.existsSync(f))
  .concat(walk(path.join(serverDir, "Server"), (n) => n.endsWith(".js"), serverSkip));
const aFiles = []
  .concat(walk(path.join(appDir, "src"), (n) => n.endsWith(".rs"), () => false))
  .concat(walk(path.join(appDir, "call-web", "src"), (n) => n.endsWith(".ts"), () => false))
  .concat(walk(path.join(appDir, "android"), (n) => n.endsWith(".java") || n.endsWith(".kt"), (n) => n === "build"))
  .concat(walk(path.join(appDir, "android", "app", "src", "main", "assets"), (n) => n.endsWith(".js"), () => false));

const S = routesIn(sFiles);
const A = routesIn(aFiles);
// Route nội bộ / chỉ dành cho máy chủ + công cụ — app không cần
const IGNORE = [/^\/api\/(mira|th07z|custom)-heartbeat$/, /^\/api\/zcheck-report$/, /^\/api\/logs$/, /^\/api\/stats$/, /^\/api\/system$/, /^\/api\/cmd$/, /^\/api\/page$/, /^\/api\/security\//, /maplib/];

const missing = [...S].filter((r) => !A.has(r) && !IGNORE.some((x) => x.test(r))).sort();
const covered = [...S].filter((r) => A.has(r)).sort();
const appOnly = [...A].filter((r) => !S.has(r)).sort();

// Gom theo nhóm (đoạn thứ 2 của đường dẫn)
function group(list) {
  const g = {};
  for (const r of list) {
    const k = r.split("/")[2] || "(gốc)";
    (g[k] = g[k] || []).push(r);
  }
  return g;
}

if (asMd) {
  console.log(`# Đối chiếu route (tự sinh bằng tools/route-diff.js)\n`);
  console.log(`- Máy chủ: ${S.size} route · App gọi: ${A.size} · App đã phủ: ${covered.length} · CHƯA phủ: ${missing.length}\n`);
  const g = group(missing);
  for (const k of Object.keys(g).sort()) console.log(`- **${k}** (${g[k].length}): ${g[k].map((x) => "`" + x.replace("/api/", "") + "`").join(" · ")}`);
  if (appOnly.length) console.log(`\n> App gọi nhưng không thấy ở máy chủ (có thể route động / sai tên — kiểm tay): ${appOnly.map((x) => "`" + x + "`").join(" · ")}`);
} else {
  console.log(`Máy chủ: ${S.size} route | App gọi: ${A.size} | đã phủ: ${covered.length} | CHƯA phủ: ${missing.length}\n`);
  const g = group(missing);
  for (const k of Object.keys(g).sort()) {
    console.log(`[${k}]`);
    for (const r of g[k]) console.log("   " + r);
  }
  if (appOnly.length) console.log(`\nApp gọi nhưng không thấy ở máy chủ (kiểm tay):\n   ` + appOnly.join("\n   "));
}
