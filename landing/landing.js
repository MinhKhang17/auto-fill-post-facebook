// Trang tải extension: đọc phiên bản + dung lượng gói từ API của server.
(function () {
  "use strict";

  // Backend thật: trang này host trên Vercel, còn gói extension nằm trên server.
  var API_BASE = "https://api.zpantry.io.vn";

  function fmtSize(bytes) {
    if (bytes >= 1024 * 1024) return (bytes / 1024 / 1024).toFixed(1).replace(".", ",") + " MB";
    return Math.max(1, Math.round(bytes / 1024)) + " KB";
  }
  function fmtDate(iso) {
    var d = new Date(iso);
    if (isNaN(d)) return "";
    return d.toLocaleDateString("vi-VN", { day: "2-digit", month: "2-digit", year: "numeric" });
  }
  function setAll(sel, text) {
    document.querySelectorAll(sel).forEach(function (el) { el.textContent = text; });
  }

  var btn = document.getElementById("btn-download-ext");
  var ok = document.getElementById("download-feedback");
  var err = document.getElementById("download-error");
  var dot = document.getElementById("ext-status-dot");
  var available = true;

  fetch(API_BASE + "/api/extension/info", { headers: { Accept: "application/json" } })
    .then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); })
    .then(function (info) {
      var v = "v" + info.version;
      setAll(".js-ext-version", v);
      setAll(".js-ext-meta", "(" + v + " · " + fmtSize(info.sizeBytes) + ")");
      setAll(".js-ext-size", "(" + fmtSize(info.sizeBytes) + ")");
      var updated = fmtDate(info.updatedAt);
      if (updated) document.getElementById("ext-updated").textContent = "Cập nhật ngày " + updated;
    })
    .catch(function () {
      available = false;
      if (dot) dot.className = "w-2 h-2 rounded-full bg-error";
    });

  if (btn) {
    btn.addEventListener("click", function (e) {
      if (!available) {
        e.preventDefault();
        err.classList.remove("hidden");
        ok.classList.add("hidden");
        return;
      }
      err.classList.add("hidden");
      ok.classList.remove("hidden");
    });
  }
})();
