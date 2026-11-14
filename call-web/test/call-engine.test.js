// Kiểm thử logic gọi (call.js do TypeScript biên dịch) bằng DOM + WebRTC giả — chạy: node test/call-engine.test.js
"use strict";
const fs = require("fs");
const path = require("path");
const assert = require("assert");
const code = fs.readFileSync(path.join(__dirname, "../../android/app/src/main/assets/call/call.js"), "utf8");

function run(role) {
  const calls = [];           // các lời gọi api
  let finished = 0;
  let evFn = null;
  const els = {};
  const mkEl = () => ({ classList: { _s: new Set(), add(c) { this._s.add(c); }, remove(c) { this._s.delete(c); }, toggle(c, f) { (f === undefined ? !this._s.has(c) : f) ? this._s.add(c) : this._s.delete(c); }, contains(c) { return this._s.has(c); } }, textContent: "", srcObject: null });
  const document = { getElementById: (id) => (els[id] = els[id] || mkEl()), body: mkEl() };
  const stream = { getTracks: () => [{ stop() {}, enabled: true }], getAudioTracks: () => [{ enabled: true }], getVideoTracks: () => [{ enabled: true }] };
  class PC {
    constructor() { this.remoteDescription = null; PC.last = this; this.added = []; this.local = null; }
    addTrack() {}
    async createOffer() { return { type: "offer", sdp: "o" }; }
    async createAnswer() { return { type: "answer", sdp: "a" }; }
    async setLocalDescription(d) { this.local = d; }
    async setRemoteDescription(d) { this.remoteDescription = d; }
    async addIceCandidate(c) { this.added.push(c); }
    close() { this.closed = true; }
  }
  const ZfNative = {
    args: () => ({ role, callId: "c1", video: false, peer: "An", convId: "dm:1" }),
    api: async (method, p, body) => { calls.push({ method, p, body }); if (p === "/api/call/ice") return { status: 200, json: { ok: true, iceServers: [], pingEveryMs: 60000 } }; return { status: 200, json: { ok: true, alive: true } }; },
    onEvent: (fn) => { evFn = fn; },
    onHangup: () => {}, speaker: () => {}, finish: () => { finished++; },
  };
  const sandbox = {
    document, ZfNative, console,
    navigator: { mediaDevices: { getUserMedia: async () => stream } },
    RTCPeerConnection: PC, RTCSessionDescription: function (d) { return d; }, RTCIceCandidate: function (c) { return c; },
    window: { setInterval, clearInterval, setTimeout, clearTimeout },
  };
  new Function(...Object.keys(sandbox), code)(...Object.values(sandbox));
  return { calls, PC, send: (ev) => evFn(ev), finished: () => finished, els };
}
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const sigs = (calls) => calls.filter((c) => c.p === "/api/call/signal").map((c) => c.body.signal);

(async () => {
  // 1) người gọi: chờ call_accepted → gửi offer đúng khuôn {type:"offer", payload}
  const a = run("caller");
  await wait(50);
  assert.strictEqual(sigs(a.calls).length, 0, "chưa accepted thì chưa gửi offer");
  a.send({ type: "call_accepted", callId: "c1" });
  await wait(50);
  const s1 = sigs(a.calls);
  assert.strictEqual(s1.length, 1);
  assert.strictEqual(s1[0].type, "offer");
  assert.strictEqual(s1[0].payload.type, "offer");
  a.send({ type: "call_accepted", callId: "c1" }); // lặp lại không được tạo offer thứ 2
  await wait(30);
  assert.strictEqual(sigs(a.calls).length, 1, "không gửi offer 2 lần");
  // answer + candidate đến trước/sau remoteDescription
  a.send({ type: "call_signal", callId: "c1", signal: { type: "candidate", payload: { candidate: "x" } } });
  a.send({ type: "call_signal", callId: "c1", signal: { type: "answer", payload: { type: "answer", sdp: "a" } } });
  await wait(50);
  assert.strictEqual(a.PC.last.remoteDescription.type, "answer");
  assert.strictEqual(a.PC.last.added.length, 1, "candidate chờ được đẩy vào sau khi có answer");
  // sự kiện của cuộc gọi khác bị bỏ qua
  a.send({ type: "call_ended", callId: "KHAC" });
  await wait(30);
  assert.strictEqual(a.finished(), 0);
  // bên kia kết thúc → đóng màn gọi sau ~1,2 giây, không gọi /end lần nữa
  a.send({ type: "call_ended", callId: "c1", reason: "declined" });
  await wait(1400);
  assert.strictEqual(a.finished(), 1);
  assert.ok(a.els.status.textContent.includes("từ chối"));
  assert.strictEqual(a.calls.filter((c) => c.p === "/api/call/end").length, 0);

  // 2) người nghe: offer đến SỚM (trước khi dựng xong PC) vẫn được trả lời
  const b = run("callee");
  b.send({ type: "call_signal", callId: "c1", signal: { type: "offer", payload: { type: "offer", sdp: "o" } } });
  await wait(80);
  const s2 = sigs(b.calls);
  assert.strictEqual(s2.length, 1);
  assert.strictEqual(s2[0].type, "answer");

  // 3) bấm kết thúc → POST /api/call/end rồi đóng
  const c = run("callee");
  await wait(30);
  c.els.bEnd.onclick();
  await wait(50);
  assert.strictEqual(c.calls.filter((x) => x.p === "/api/call/end").length, 1);
  assert.strictEqual(c.finished(), 1);
  assert.ok(c.PC.last.closed);
  console.log("OK — call-engine: 3 kịch bản (gọi / nghe-offer-sớm / kết thúc) đều qua");
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });
