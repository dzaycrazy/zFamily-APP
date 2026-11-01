(function () {
  const Cap = window.Capacitor;
  if (!Cap || !Cap.isNativePlatform || !Cap.isNativePlatform()) return;
  document.documentElement.classList.add("in-app");
  const P = Cap.Plugins || {};

  // Nút Back Android: lùi trang, ở gốc thì bấm 2 lần mới thoát
  let lastBack = 0;
  if (P.App) {
    P.App.addListener("backButton", ({ canGoBack }) => {
      if (canGoBack) return history.back();
      const now = Date.now();
      if (now - lastBack < 2000) return P.App.exitApp();
      lastBack = now;
      alert("Bấm lần nữa để thoát");
    });
  }

  // Link ngoài → mở trình duyệt thật
  document.addEventListener("click", (e) => {
    const a = e.target.closest("a[href]");
    if (a && a.href.startsWith("http") && !a.href.includes(location.host)) {
        e.preventDefault();
        window.open(a.href, "_system");
    }
  });
})();
