/* Trang chờ / mất kết nối của app zFamily — giao diện dựng bằng JS (offline.html chỉ có khung trống), kiểu dáng ở offline.css.
   Logic: kiểm tra máy chủ (probe) → có phản hồi thì chuyển sang zFamily; chưa thì tự thử lại, giãn dần. */
(function () {
  "use strict";
  var SERVER = "https://linecess.dzaycrazy.dpdns.org";   // trùng server.url trong capacitor.config.json

  var TXT = {
    vi: {
      tOff: "Không có kết nối mạng", dOff: "Máy đang ngoại tuyến nên chưa mở được zFamily. Bật Wi-Fi hoặc dữ liệu di động, app sẽ tự kết nối lại.",
      tDown: "Không kết nối được máy chủ", dDown: "Mạng vẫn hoạt động nhưng zFamily chưa phản hồi. Máy chủ có thể đang bảo trì, hoặc mạng / VPN đang chặn tên miền.",
      tBad: "Máy chủ đang gặp sự cố", dBad: "zFamily có phản hồi nhưng báo lỗi. Thường do máy chủ đang khởi động lại hoặc bảo trì. App tự thử lại, giãn dần thời gian.",
      tWait: "Đang kết nối…", dWait: "Đang kiểm tra kết nối tới máy chủ zFamily.", tOk: "Đã kết nối", dOk: "Đang mở zFamily…",
      pOff: "Ngoại tuyến", pDown: "Mất kết nối", pBad: "Lỗi máy chủ", pWait: "Đang kiểm tra", pOk: "Sẵn sàng",
      retry: "Thử lại ngay", retrying: "Đang thử…", opening: "Đang mở…", auto: "Tự thử lại sau {n} giây", autoOff: "Sẽ tự kết nối khi có mạng trở lại",
      more: "Gợi ý và chi tiết", hStatus: "Trạng thái", kNet: "Mạng của máy", kSrv: "Máy chủ zFamily",
      on: "Đã kết nối", off: "Mất kết nối", sOk: "Sẵn sàng", sDown: "Không phản hồi", sBad: "Báo lỗi", sWait: "Đang kiểm tra…",
      hTips: "Có thể thử",
      tips: ["Bật Wi-Fi hoặc dữ liệu di động, tắt chế độ máy bay.", "Thử đổi giữa Wi-Fi và 4G/5G.", "Tắt VPN hoặc “DNS riêng” (Private DNS) nếu đang bật.", "Đợi vài phút rồi thử lại, máy chủ có thể đang khởi động lại."],
      hTech: "Kỹ thuật", tServer: "Máy chủ", tTries: "Số lần thử", tBounce: "Lần bị đẩy về", tLast: "Kiểm tra lúc", tErr: "Lỗi", none: "—",
      bounceErr: "Máy chủ trả lỗi khi mở trang (lần {n})", timeout: "Hết giờ (7 giây)"
    },
    en: {
      tOff: "No internet connection", dOff: "This device is offline, so zFamily can't open. Turn on Wi-Fi or mobile data and the app will reconnect.",
      tDown: "Can't reach the server", dDown: "Your network works, but zFamily isn't responding. The server may be under maintenance, or a network / VPN is blocking the domain.",
      tBad: "The server is having problems", dBad: "zFamily responded with an error. The server is usually restarting or under maintenance. The app retries, waiting longer each time.",
      tWait: "Connecting…", dWait: "Checking the connection to the zFamily server.", tOk: "Connected", dOk: "Opening zFamily…",
      pOff: "Offline", pDown: "No connection", pBad: "Server error", pWait: "Checking", pOk: "Ready",
      retry: "Try again now", retrying: "Trying…", opening: "Opening…", auto: "Retrying in {n}s", autoOff: "Will reconnect when the network is back",
      more: "Tips and details", hStatus: "Status", kNet: "Device network", kSrv: "zFamily server",
      on: "Connected", off: "Offline", sOk: "Ready", sDown: "Not responding", sBad: "Error", sWait: "Checking…",
      hTips: "Things to try",
      tips: ["Turn on Wi-Fi or mobile data, turn off airplane mode.", "Switch between Wi-Fi and 4G/5G.", "Turn off VPN or Private DNS if enabled.", "Wait a few minutes and retry, the server may be restarting."],
      hTech: "Technical", tServer: "Server", tTries: "Attempts", tBounce: "Bounced back", tLast: "Last check", tErr: "Error", none: "—",
      bounceErr: "Server returned an error while opening (#{n})", timeout: "Timeout (7s)"
    }
  };
  var lang = /^vi/i.test(navigator.language || "vi") ? "vi" : "en", S = TXT[lang];
  document.documentElement.lang = lang;

  /* ---------- dựng giao diện ---------- */
  function h(tag, props, kids) {
    var e = document.createElement(tag), k;
    for (k in (props || {})) {
      if (k === "class") e.className = props[k];
      else if (k.slice(0, 2) === "on") e.addEventListener(k.slice(2), props[k]);
      else e.setAttribute(k, props[k]);
    }
    (kids || []).forEach(function (c) { e.appendChild(typeof c === "string" ? document.createTextNode(c) : c); });
    return e;
  }
  var R = {};   // các phần tử cần cập nhật
  function row(key) { var v = h("span", {}, []); R[key] = v; return v; }
  function line(label, valueEl) { return h("li", {}, [h("span", { "data-k": 1 }, [label]), valueEl]); }

  // biểu tượng trạng thái (nét mảnh, vẽ bằng SVG, màu theo trạng thái)
  var ICONS = {
    off: '<svg viewBox="0 0 24 24"><path d="M2.5 8.8a14.5 14.5 0 0 1 19 0M5.8 12.4a9.8 9.8 0 0 1 12.4 0M9.2 16a5 5 0 0 1 5.6 0M12 19.6h.01M4 4l16 16"/></svg>',
    down: '<svg viewBox="0 0 24 24"><rect x="3" y="4" width="18" height="6.5" rx="2"/><rect x="3" y="13.5" width="18" height="6.5" rx="2"/><path d="M7 7.25h.01M7 16.75h.01M4 3l16 18"/></svg>',
    bad: '<svg viewBox="0 0 24 24"><path d="M12 3.6l9.4 16.4H2.6zM12 10v4.4M12 17.4h.01"/></svg>',
    wait: '<svg viewBox="0 0 24 24" class="sp"><path d="M12 3a9 9 0 1 0 9 9"/></svg>',
    ok: '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M7.8 12.4l3 3 5.4-6"/></svg>'
  };
  R.icon = h("div", { class: "ico" });
  R.pillTxt = h("span");
  R.title = h("h1"); R.desc = h("p", { class: "desc" });
  R.lbl = h("span"); R.cd = h("span", { class: "cd" }); R.pg = h("i", { class: "pg" });
  R.btn = h("button", { class: "btn", type: "button", onclick: function () { check(true); } }, [R.lbl, h("span", { class: "spin" }), R.cd, R.pg]);
  R.note = h("div", { class: "note", "aria-live": "polite" });
  R.moreBtn = h("button", { class: "more", type: "button", "aria-expanded": "false", onclick: function () {
    var open = R.sheet.hidden; R.sheet.hidden = !open; R.moreBtn.setAttribute("aria-expanded", open ? "true" : "false");
    if (open) setTimeout(function () { R.sheet.scrollIntoView({ behavior: "smooth", block: "nearest" }); }, 30);
  } }, [S.more]);
  R.sheet = h("section", { class: "sheet", hidden: "" }, [
    h("h2", {}, [S.hStatus]),
    h("ul", {}, [line(S.kNet, row("vNet")), line(S.kSrv, row("vSrv"))]),
    h("h2", {}, [S.hTips]),
    h("ul", { class: "tips" }, S.tips.map(function (t) { return h("li", {}, [t]); })),
    h("h2", {}, [S.hTech]),
    h("ul", {}, [line(S.tServer, h("span", {}, [SERVER.replace(/^https?:\/\//, "")])), line(S.tTries, row("xTries")), line(S.tBounce, row("xBounce")), line(S.tLast, row("xLast")), line(S.tErr, row("xErr"))])
  ]);

  var app = document.getElementById("app");
  app.appendChild(h("div", { class: "shell", id: "shell", "data-st": "wait" }, [
    h("header", { class: "top" }, [
      h("img", { class: "logo", src: "icon.png", alt: "", onerror: function () { this.style.visibility = "hidden"; } }),
      h("span", { class: "word" }, ["zFamily"]),
      h("span", { class: "pill" }, [h("i", { class: "dot" }), R.pillTxt])
    ]),
    h("main", { class: "main" }, [R.icon, R.title, R.desc]),
    R.btn, R.note, R.moreBtn, R.sheet
  ]));

  /* ---------- chống lặp: nhớ lần chuyển sang máy chủ gần nhất ----------
     Bị đẩy về trang này trong 25 giây = máy chủ trả lỗi HTTP (fetch no-cors không thấy mã lỗi) → chờ giãn dần 8→15→30→60 giây, KHÔNG tự chuyển lại ngay. */
  var KEY = "zf_nav", WINDOW_MS = 25000, GUARD = [8, 15, 30, 60];
  function readNav() { try { return JSON.parse(localStorage.getItem(KEY) || "{}") || {}; } catch (e) { return {}; } }
  function writeNav(o) { try { localStorage.setItem(KEY, JSON.stringify(o)); } catch (e) {} }
  var boot = Date.now(), nav = readNav();
  var bounced = !!nav.t && boot - nav.t >= 0 && boot - nav.t < WINDOW_MS;
  var bounces = bounced ? (nav.n || 0) + 1 : 0;
  var guardUntil = bounced ? boot + GUARD[Math.min(bounces - 1, GUARD.length - 1)] * 1000 : 0;
  writeNav({ t: 0, n: bounces });

  var srv = bounced ? "bad" : "wait", tries = 0, lastErr = bounced ? S.bounceErr.replace("{n}", bounces) : "", lastAt = "",
      timer = null, left = 0, busy = false, leaving = false, backoff = [6, 10, 15, 25, 40], badN = bounces;

  var shown = {};   // chỉ chạy hiệu ứng khi chữ thật sự đổi
  function setText(el, key, txt, anim) {
    if (shown[key] === txt) return; shown[key] = txt; el.textContent = txt;
    if (anim) { el.classList.remove("swap"); void el.offsetWidth; el.classList.add("swap"); }
  }
  function tone(el, cls) { el.className = cls || ""; }

  function render() {
    var net = navigator.onLine !== false;
    var st = srv === "ok" ? "ok" : (!net ? "off" : (srv === "bad" ? "bad" : (srv === "down" ? "down" : "wait")));
    document.getElementById("shell").setAttribute("data-st", st);
    var K = { ok: ["tOk", "dOk", "pOk"], off: ["tOff", "dOff", "pOff"], down: ["tDown", "dDown", "pDown"], bad: ["tBad", "dBad", "pBad"], wait: ["tWait", "dWait", "pWait"] }[st];
    if (shown.icon !== st) { shown.icon = st; R.icon.innerHTML = ICONS[st === "off" ? "off" : st]; }   // ICONS là hằng của trang, không chứa dữ liệu người dùng
    setText(R.title, "title", S[K[0]], true); setText(R.desc, "desc", S[K[1]], true); setText(R.pillTxt, "pill", S[K[2]]);

    setText(R.vNet, "vNet", net ? S.on : S.off); tone(R.vNet, net ? "v-ok" : "v-bad");
    setText(R.vSrv, "vSrv", srv === "ok" ? S.sOk : (srv === "bad" ? S.sBad : (srv === "down" ? S.sDown : S.sWait)));
    tone(R.vSrv, srv === "ok" ? "v-ok" : (srv === "wait" ? "v-wait" : "v-bad"));
    setText(R.xTries, "xTries", String(tries)); setText(R.xBounce, "xBounce", String(bounces));
    setText(R.xLast, "xLast", lastAt || S.none); setText(R.xErr, "xErr", lastErr || S.none);

    setText(R.lbl, "lbl", srv === "ok" ? S.opening : (busy ? S.retrying : S.retry));
    setText(R.cd, "cd", (left > 0 && !busy && srv !== "ok" && net) ? left + "s" : "");
    R.btn.className = "btn" + (busy ? " busy" : ""); R.btn.disabled = busy || leaving || srv === "ok";
    setText(R.note, "note", srv === "ok" ? "" : (!net ? S.autoOff : (left > 0 && !busy ? S.auto.replace("{n}", left) : "")));
  }

  function bar(sec) {   // vạch đếm ngược chạy mượt trong nút
    var f = R.pg;
    f.style.transition = "none"; f.style.transform = "scaleX(1)"; void f.offsetWidth;
    if (sec > 0) { f.style.transition = "transform " + sec + "s linear"; f.style.transform = "scaleX(0)"; } else f.style.transform = "scaleX(0)";
  }
  function stopTimer() { if (timer) { clearInterval(timer); timer = null; } left = 0; bar(0); }
  function guardLeft() { return guardUntil > Date.now() ? Math.ceil((guardUntil - Date.now()) / 1000) : 0; }
  function schedule(sec) {
    stopTimer();
    left = sec || (srv === "bad" ? GUARD[Math.min(Math.max(badN - 1, 0), GUARD.length - 1)] : backoff[Math.min(Math.max(tries - 1, 0), backoff.length - 1)]);
    bar(left);
    timer = setInterval(function () {
      if (navigator.onLine === false) { render(); return; }   // chưa có mạng: chờ sự kiện "online"
      left--; if (left <= 0) { stopTimer(); check(false); } else render();
    }, 1000);
    render();
  }

  // Thử đọc mã HTTP thật (cần máy chủ bật CORS); không đọc được thì chỉ xác nhận "có phản hồi" bằng no-cors
  function probe(signal) {
    var url = SERVER + "/?zf=" + Date.now();
    return fetch(url, { mode: "cors", cache: "no-store", signal: signal })
      .then(function (r) { return { status: r.status }; },
            function () { return fetch(url, { mode: "no-cors", cache: "no-store", signal: signal }).then(function () { return { status: 0 }; }); });
  }
  function go() {
    if (leaving) return; leaving = true;
    writeNav({ t: Date.now(), n: bounces });          // ghi mốc để lần sau nhận ra việc bị đẩy ngược về
    document.body.classList.add("leaving"); render();
    setTimeout(function () { location.replace(SERVER); }, 320);
  }
  function stamp() { var d = new Date(); lastAt = ("0" + d.getHours()).slice(-2) + ":" + ("0" + d.getMinutes()).slice(-2) + ":" + ("0" + d.getSeconds()).slice(-2); }
  function check(manual) {
    if (busy || leaving) return;
    var g = guardLeft();
    if (!manual && g > 0) { if (srv !== "bad") srv = "bad"; schedule(g); return; }   // đang trong thời gian chờ chống lặp
    busy = true; stopTimer(); srv = "wait"; tries++; render();
    var ctl = ("AbortController" in window) ? new AbortController() : null, to = setTimeout(function () { if (ctl) ctl.abort(); }, 7000);
    probe(ctl ? ctl.signal : undefined)
      .then(function (r) {
        clearTimeout(to); busy = false; stamp();
        if (r.status >= 400) { badN++; srv = "bad"; lastErr = "HTTP " + r.status; schedule(); return; }
        srv = "ok"; lastErr = ""; render(); setTimeout(go, 600);
      })
      .catch(function (e) { clearTimeout(to); busy = false; srv = "down"; lastErr = (e && (e.name === "AbortError" ? S.timeout : e.message)) || "Network error"; stamp(); schedule(); });
  }

  window.addEventListener("online", function () { check(false); });
  window.addEventListener("offline", function () { srv = "down"; render(); });
  document.addEventListener("visibilitychange", function () { if (document.visibilityState === "visible" && srv !== "ok") check(false); });

  render();
  if (bounced) { stamp(); schedule(guardLeft()); } else check(false);
})();
