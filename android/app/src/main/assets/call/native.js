/* native.js — cầu nối JavaScript ↔ Java cho màn gọi.
 *
 * `Zf` là đối tượng Java (CallActivity.Js, addJavascriptInterface). File này bọc nó thành API Promise gọn gàng,
 * để call.ts (TypeScript) không phải biết gì về WebView:
 *   ZfNative.args()                → thông số cuộc gọi {role, callId, video, peer, base, cookie…}
 *   ZfNative.api(method, path, body) → Promise<{status, json}>   (HTTPS tới máy chủ zFamily, do Java thực hiện)
 *   ZfNative.onEvent(fn)           → nhận sự kiện SSE call_* (Rust → Java → đây)
 *   ZfNative.onHangup(fn)          → người dùng bấm nút Back của Android
 *   ZfNative.speaker(on) · ZfNative.finish()
 */
(function () {
  "use strict";
  var pending = {};
  var seq = 0;
  var eventFn = null;
  var hangupFn = null;
  var early = [];

  // Java gọi: kết quả của Zf.api
  window.__zfApi = function (id, status, text) {
    var p = pending[id];
    if (!p) return;
    delete pending[id];
    var json = null;
    try { json = JSON.parse(text); } catch (e) { json = null; }
    p(status, json);
  };
  // Java gọi: 1 sự kiện SSE (chuỗi JSON)
  window.__zfEvent = function (s) {
    var ev = null;
    try { ev = JSON.parse(s); } catch (e) { return; }
    if (eventFn) eventFn(ev); else early.push(ev);
  };
  window.__zfHangup = function () { if (hangupFn) hangupFn(); else window.ZfNative.finish(); };

  window.ZfNative = {
    args: function () {
      try { return JSON.parse(Zf.init()); } catch (e) { return {}; }
    },
    api: function (method, path, body) {
      return new Promise(function (resolve) {
        var id = "r" + (++seq);
        var timer = setTimeout(function () {
          if (pending[id]) { delete pending[id]; resolve({ status: 0, json: { ok: false, message: "Hết thời gian chờ máy chủ" } }); }
        }, 25000);
        pending[id] = function (status, json) { clearTimeout(timer); resolve({ status: status, json: json }); };
        Zf.api(id, method, path, body ? JSON.stringify(body) : "");
      });
    },
    onEvent: function (fn) {
      eventFn = fn;
      // đưa cho nó những sự kiện đến sớm hơn lúc đăng ký
      var e;
      while ((e = early.shift())) fn(e);
      Zf.ready();
    },
    onHangup: function (fn) { hangupFn = fn; },
    speaker: function (on) { Zf.speaker(!!on); },
    finish: function () { Zf.finishCall(); }
  };
})();
