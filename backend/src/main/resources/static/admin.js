// Trang quản lý Kho Hàng FB — HTML/JS thuần, chạy cùng origin với backend
// (Spring Boot phục vụ từ classpath:/static), nên không cần CORS.
(() => {
  "use strict";

  const TYPE_LABEL = { FOOD: "Đồ ăn", HOUSE: "Nhà", SECONDHAND: "Đồ cũ" };
  const READINESS_LABEL = {
    READY: "Sẵn sàng",
    MISSING_IMAGE: "Thiếu ảnh",
    MISSING_TEMPLATE: "Thiếu mẫu",
    DRAFT: "Nháp",
    HIDDEN: "Ẩn"
  };

  const $ = (sel, root = document) => root.querySelector(sel);
  const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));

  let products = [];
  let current = null;      // chi tiết sản phẩm đang mở (B1), null = đang tạo mới
  let searchTimer = null;

  // ---------- Tiện ích ----------

  function esc(s) {
    return String(s ?? "").replace(/[&<>"']/g, (c) => (
      { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]
    ));
  }

  function fmtDate(s) {
    if (!s) return "—";
    const d = new Date(s);
    return isNaN(d) ? s : d.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
  }

  function fmtBytes(n) {
    if (n == null) return "";
    if (n < 1024) return n + " B";
    if (n < 1024 * 1024) return (n / 1024).toFixed(0) + " KB";
    return (n / 1024 / 1024).toFixed(1) + " MB";
  }

  let toastTimer = null;
  function toast(msg, kind = "") {
    const el = $("#toast");
    el.textContent = msg;
    el.className = "toast " + kind;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.add("hidden"), kind === "error" ? 6000 : 2500);
  }

  class ApiError extends Error {
    constructor(status, body) {
      let msg = (body && body.message) || ("Lỗi HTTP " + status);
      if (body && body.fields) {
        msg += "\n" + Object.entries(body.fields).map(([k, v]) => `• ${k}: ${v}`).join("\n");
      }
      super(msg);
      this.status = status;
      this.body = body;
    }
  }

  async function api(path, { method = "GET", body, form } = {}) {
    const opts = { method, headers: { Accept: "application/json" } };
    if (form) {
      opts.body = form;
    } else if (body !== undefined) {
      opts.headers["Content-Type"] = "application/json";
      opts.body = JSON.stringify(body);
    }
    const res = await fetch(path, opts);
    if (res.status === 204) return null;
    const text = await res.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch (_) { data = { message: text }; }
    if (!res.ok) throw new ApiError(res.status, data);
    return data;
  }

  async function run(fn, okMsg) {
    try {
      const r = await fn();
      if (okMsg) toast(okMsg, "ok");
      return r;
    } catch (e) {
      console.error(e);
      toast(e.message || String(e), "error");
      return undefined;
    }
  }

  // ---------- Loading đồng hồ cát ----------
  // Chỉ hiện nếu việc kéo dài quá 150 ms, để thao tác nhanh không bị nháy.

  let loadingCount = 0, loadingTimer = null;
  function showLoading(text) {
    $("#loading-text").textContent = text || "Đang tải...";
    if (++loadingCount === 1) {
      clearTimeout(loadingTimer);
      loadingTimer = setTimeout(() => $("#loading-overlay").classList.remove("hidden"), 150);
    }
  }
  function hideLoading() {
    loadingCount = Math.max(0, loadingCount - 1);
    if (!loadingCount) {
      clearTimeout(loadingTimer);
      $("#loading-overlay").classList.add("hidden");
    }
  }
  async function withLoading(text, fn) {
    showLoading(text);
    try { return await fn(); } finally { hideLoading(); }
  }

  // ---------- Trạng thái "chưa lưu" ----------

  let dirty = false;
  function setDirty(v) {
    dirty = !!v;
    $("#dirty-indicator").classList.toggle("hidden", !dirty);
    $(".save-bar").classList.toggle("is-dirty", dirty);
  }

  window.addEventListener("beforeunload", (e) => {
    if (!dirty) return;
    e.preventDefault();
    e.returnValue = "";
  });

  // Hỏi trước khi rời sản phẩm đang sửa. Trả về true nếu được phép đi tiếp.
  function confirmLeave() {
    if (!dirty) return Promise.resolve(true);
    const modal = $("#unsaved-modal");
    modal.classList.remove("hidden");
    $("#btn-unsaved-save").focus();
    return new Promise((resolve) => {
      const done = async (choice) => {
        modal.classList.add("hidden");
        modal.removeEventListener("click", onClick);
        document.removeEventListener("keydown", onKey);
        if (choice === "discard") { setDirty(false); resolve(true); }
        else if (choice === "save") resolve(await saveAll());
        else resolve(false);
      };
      const onClick = (e) => {
        if (e.target.id === "unsaved-modal" || e.target.id === "btn-unsaved-stay") done("stay");
        else if (e.target.id === "btn-unsaved-discard") done("discard");
        else if (e.target.id === "btn-unsaved-save") done("save");
      };
      const onKey = (e) => { if (e.key === "Escape") done("stay"); };
      modal.addEventListener("click", onClick);
      document.addEventListener("keydown", onKey);
    });
  }

  // ---------- Thẻ thu gọn được ----------

  $$(".card.collapsible").forEach((card) => {
    const key = "kho.collapse." + card.dataset.collapseKey;
    const btn = $(".btn-collapse", card);
    const apply = (collapsed) => {
      card.classList.toggle("collapsed", collapsed);
      btn.textContent = collapsed ? "Mở rộng" : "Thu gọn";
      btn.setAttribute("aria-expanded", String(!collapsed));
    };
    try { apply(localStorage.getItem(key) === "1"); } catch (_) { apply(false); }
    btn.addEventListener("click", () => {
      const collapsed = !card.classList.contains("collapsed");
      apply(collapsed);
      try { localStorage.setItem(key, collapsed ? "1" : "0"); } catch (_) { /* bỏ qua */ }
    });
    card._expand = () => apply(false);
  });

  // ---------- Tabs ----------

  $$(".tab").forEach((btn) => btn.addEventListener("click", () => {
    $$(".tab").forEach((b) => b.classList.toggle("active", b === btn));
    $$(".tab-page").forEach((p) => p.classList.add("hidden"));
    $("#tab-" + btn.dataset.tab).classList.remove("hidden");
    if (btn.dataset.tab === "shared") loadShared();
    if (btn.dataset.tab === "settings") loadSettings();
    if (btn.dataset.tab === "groups") loadGroups();
  }));

  // ---------- Health ----------

  async function loadHealth() {
    const el = $("#health");
    try {
      const h = await api("/api/health");
      el.className = "health ok";
      el.textContent = `Backend ${h.version || ""} · ${h.productCount ?? "?"} sản phẩm · ${h.assetCount ?? "?"} ảnh`;
    } catch (_) {
      el.className = "health down";
      el.textContent = "Mất kết nối backend";
    }
  }

  // ---------- Danh sách sản phẩm ----------

  async function loadProducts() {
    const params = new URLSearchParams();
    const q = $("#search").value.trim();
    const type = $("#filter-type").value;
    if (q) params.set("q", q);
    if (type) params.set("type", type);
    const data = await run(() => api("/api/products" + (params.toString() ? "?" + params : "")));
    products = Array.isArray(data) ? data : [];
    renderProductList();
  }

  function renderProductList() {
    const ul = $("#product-list");
    if (!products.length) {
      ul.innerHTML = `<li class="list-empty">Chưa có sản phẩm nào.</li>`;
      return;
    }
    ul.innerHTML = products.map((p) => `
      <li data-id="${p.id}" class="${current && current.id === p.id ? "active" : ""}">
        ${p.thumbUrl ? `<img src="${esc(p.thumbUrl)}?w=100" alt="">` : `<div class="noimg"></div>`}
        <div class="meta">
          <div class="name">${esc(p.name)}</div>
          <div class="sub">${TYPE_LABEL[p.type] || p.type} · ${p.enabledAssetCount}/${p.assetCount} ảnh · ${p.templateCount} mẫu · ${esc(p.lastPostedLabel || "")}</div>
        </div>
        <span class="badge ${p.readiness}">${READINESS_LABEL[p.readiness] || p.readiness}</span>
      </li>`).join("");
  }

  $("#product-list").addEventListener("click", async (e) => {
    const li = e.target.closest("li[data-id]");
    if (!li) return;
    const id = Number(li.dataset.id);
    if (current && current.id === id) return;
    if (await confirmLeave()) openProduct(id);
  });

  $("#search").addEventListener("input", () => {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(loadProducts, 250);
  });
  $("#filter-type").addEventListener("change", loadProducts);

  // ---------- Chi tiết sản phẩm ----------

  async function openProduct(id) {
    const d = await withLoading("Đang tải sản phẩm...", () => run(() => api(`/api/products/${id}`)));
    if (!d) return;
    current = d;
    renderDetail();
    renderProductList();
  }

  function newProduct() {
    current = null;
    renderDetail();
    renderProductList();
    $("#product-form").closest(".card")._expand();
    $("#product-form").name.focus();
  }
  $("#btn-new-product").addEventListener("click", async () => {
    if (await confirmLeave()) newProduct();
  });

  function renderDetail() {
    $("#detail-empty").classList.add("hidden");
    $("#detail-body").classList.remove("hidden");
    const f = $("#product-form");
    const p = current || { name: "", type: "FOOD", status: "DRAFT", note: "" };
    f.name.value = p.name || "";
    f.type.value = p.type || "FOOD";
    f.status.value = p.status || "DRAFT";
    f.note.value = p.note || "";

    $("#detail-title").textContent = current ? current.name : "Sản phẩm mới";
    const badge = $("#detail-readiness");
    if (current) {
      badge.className = "badge " + current.readiness;
      badge.textContent = READINESS_LABEL[current.readiness] || current.readiness;
      badge.title = current.readiness === "READY"
        ? "Sản phẩm sẽ hiện trong popup extension"
        : "Chưa hiện trong popup: cần trạng thái Sẵn sàng, ít nhất 1 ảnh đang dùng và 1 mẫu đang dùng";
    } else {
      badge.className = "badge hidden";
    }
    $("#btn-delete-product").classList.toggle("hidden", !current);
    $("#detail-extra").classList.toggle("hidden", !current);
    $("#btn-save-all").textContent = current ? "Lưu thông tin sản phẩm" : "Tạo sản phẩm";
    $("#save-hint").textContent = current
      ? "Tên, trạng thái, thông tin sản phẩm và mẫu bài được lưu cùng một lần. Ảnh lưu ngay khi tải lên."
      : "Tạo sản phẩm trước, sau đó thêm thông tin, mẫu bài và ảnh.";
    setDirty(false);
    if (!current) return;

    renderAttrs(current.attributes || {});
    renderTemplates();
    renderAssets();
  }

  // ---------- Lưu một lần: sản phẩm + thông tin + mẫu bài ----------

  let saving = null;
  function saveAll() {
    if (!saving) saving = doSaveAll().finally(() => { saving = null; });
    return saving;
  }

  async function doSaveAll() {
    const f = $("#product-form");
    if (!f.reportValidity()) {
      f.closest(".card")._expand();
      return false;
    }
    let attrs = null;
    if (current) {
      if (!validateAttrs()) {
        $("#attr-rows").closest(".card")._expand();
        toast("Sửa các tên gọi đang báo đỏ trong Thông tin sản phẩm trước khi lưu.", "error");
        const bad = $("#attr-rows tr.invalid .attr-key");
        if (bad) bad.focus();
        return false;
      }
      attrs = collectAttrs();
    }
    const body = {
      name: f.name.value.trim(),
      type: f.type.value,
      status: f.status.value,
      note: f.note.value
    };
    const creating = !current;
    showLoading(creating ? "Đang tạo sản phẩm..." : "Đang lưu thông tin sản phẩm...");
    try {
      if (creating) {
        current = await api("/api/products", { method: "POST", body });
      } else {
        await api(`/api/products/${current.id}`, { method: "PUT", body });
        await api(`/api/products/${current.id}/attributes`, { method: "PUT", body: attrs });
        if (productTplBlock) await productTplBlock.saveAll();
        current = await api(`/api/products/${current.id}`);
      }
      renderDetail();
      loadProducts();
      toast(creating ? "Đã tạo sản phẩm" : "Đã lưu thông tin sản phẩm", "ok");
      return true;
    } catch (e) {
      console.error(e);
      toast("Chưa lưu được: " + (e.message || e), "error");
      return false;
    } finally {
      hideLoading();
    }
  }

  $("#btn-save-all").addEventListener("click", () => saveAll());
  $("#product-form").addEventListener("submit", (e) => { e.preventDefault(); saveAll(); });
  $("#product-form").addEventListener("input", () => setDirty(true));
  $("#product-form").addEventListener("change", () => setDirty(true));
  document.addEventListener("keydown", (e) => {
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s" && !$("#detail-body").classList.contains("hidden")
        && !$("#tab-products").classList.contains("hidden")) {
      e.preventDefault();
      saveAll();
    }
  });

  $("#btn-delete-product").addEventListener("click", async () => {
    if (!current) return;
    if (!confirm(`Xoá "${current.name}"?\nẢnh sẽ được chuyển vào thư mục _deleted, không mất hẳn.`)) return;
    const ok = await withLoading("Đang xoá sản phẩm...",
      () => run(() => api(`/api/products/${current.id}`, { method: "DELETE" }), "Đã xoá sản phẩm"));
    if (ok === undefined) return;
    setDirty(false);
    current = null;
    $("#detail-body").classList.add("hidden");
    $("#detail-empty").classList.remove("hidden");
    loadProducts();
  });

  // Chỉ làm mới phần ảnh và nhãn sẵn sàng, không đụng tới các ô đang sửa dở.
  async function refreshAssets() {
    if (!current) return;
    const id = current.id;
    const d = await run(() => api(`/api/products/${id}`));
    if (d && current && current.id === id) {
      current.assets = d.assets;
      current.readiness = d.readiness;
      const badge = $("#detail-readiness");
      badge.className = "badge " + d.readiness;
      badge.textContent = READINESS_LABEL[d.readiness] || d.readiness;
      renderAssets();
    }
    loadProducts();
  }

  // ---------- Thuộc tính ----------

  const KEY_RE = /^[a-z0-9_]{1,50}$/;

  // "Giá bán" -> "gia_ban"
  function slugKey(str) {
    return String(str).normalize("NFD").replace(/[\u0300-\u036f]/g, "")
      .replace(/[đĐ]/g, "d").toLowerCase().trim()
      .replace(/[^a-z0-9]+/g, "_").replace(/^_+|_+$/g, "").slice(0, 50);
  }

  function attrRow(k = "", v = "") {
    const tr = document.createElement("tr");
    tr.innerHTML = `
      <td><input class="input mono attr-key" value="${esc(k)}" placeholder="gia" spellcheck="false" autocomplete="off"><div class="attr-err"></div></td>
      <td><input class="input attr-val" value="${esc(v)}" placeholder="45"></td>
      <td><button type="button" class="btn sm danger attr-del" title="Xoá dòng">✕</button></td>`;
    return tr;
  }

  // Báo đỏ ngay khi tên gọi có dấu, khoảng trắng, chữ hoa hoặc bị trùng.
  function validateAttrs() {
    const seen = new Set();
    let bad = 0;
    $$("#attr-rows tr").forEach((tr) => {
      const k = $(".attr-key", tr).value.trim();
      let msg = "";
      if (k && !KEY_RE.test(k)) {
        const fix = slugKey(k);
        msg = "Không dùng dấu, khoảng trắng hay chữ hoa." +
          (fix && fix !== k ? ` Đổi thành <button type="button" class="link-btn attr-fix" data-fix="${esc(fix)}">${esc(fix)}</button>?` : "");
      } else if (k && seen.has(k)) {
        msg = "Trùng với một dòng ở trên.";
      }
      if (k) seen.add(k);
      tr.classList.toggle("invalid", !!msg);
      const err = $(".attr-err", tr);
      if (err.innerHTML !== msg) err.innerHTML = msg;
      if (msg) bad++;
    });
    $("#attr-key-error").classList.toggle("hidden", !bad);
    return bad === 0;
  }

  function collectAttrs() {
    const map = {};
    $$("#attr-rows tr").forEach((tr) => {
      const k = $(".attr-key", tr).value.trim();
      if (k) map[k] = $(".attr-val", tr).value;
    });
    return map;
  }

  function renderAttrs(attrs) {
    const tb = $("#attr-rows");
    tb.innerHTML = "";
    Object.entries(attrs).forEach(([k, v]) => tb.appendChild(attrRow(k, v)));
    if (!tb.children.length) tb.appendChild(attrRow());
    validateAttrs();
  }

  $("#btn-add-attr").addEventListener("click", () => {
    const tr = attrRow();
    $("#attr-rows").appendChild(tr);
    $(".attr-key", tr).focus();
  });

  $("#attr-rows").addEventListener("input", () => {
    validateAttrs();
    setDirty(true);
  });
  $("#attr-rows").addEventListener("click", (e) => {
    const fix = e.target.closest(".attr-fix");
    if (fix) {
      const input = $(".attr-key", fix.closest("tr"));
      input.value = fix.dataset.fix;
      validateAttrs();
      setDirty(true);
      input.focus();
    } else if (e.target.closest(".attr-del")) {
      e.target.closest("tr").remove();
      if (!$("#attr-rows tr")) $("#attr-rows").appendChild(attrRow());
      validateAttrs();
      setDirty(true);
    } else {
      return;
    }
    if (productTplBlock) productTplBlock.refreshAttrs();
  });

  // ---------- Mẫu bài: câu hoàn chỉnh + thẻ thông tin kéo thả ----------
  //
  // Mẫu lưu xuống backend vẫn là chuỗi có {{khoa}}. Trong ô soạn, mỗi {{khoa}}
  // hiện thành một thẻ (không sửa được chữ bên trong), kéo qua trái/phải để đổi
  // chỗ, bấm × để gỡ. Không còn dùng cú pháp {a|b}: mỗi mẫu là một câu hoàn chỉnh,
  // "Sinh bản khác" chuyển sang mẫu kế tiếp.

  const TOKEN_LABELS = { ten: "Tên", gia: "Giá", khau_phan: "Khẩu phần", khu_vuc: "Khu vực", so_luong: "Số lượng" };

  function tokenLabel(key) {
    if (TOKEN_LABELS[key]) return TOKEN_LABELS[key];
    const s = key.replace(/_/g, " ");
    return s.charAt(0).toUpperCase() + s.slice(1);
  }

  function createChip(key) {
    const chip = document.createElement("span");
    chip.className = "attr-chip";
    chip.contentEditable = "false";
    chip.draggable = true;
    chip.dataset.key = key;
    chip.title = "{{" + key + "}} — kéo để đổi chỗ";
    chip.innerHTML = `<span class="grip" aria-hidden="true">⋮⋮</span><span>${esc(tokenLabel(key))}</span><button type="button" class="chip-x" aria-label="Bỏ thẻ" tabindex="-1">×</button>`;
    return chip;
  }

  // chuỗi mẫu -> nội dung ô soạn
  function fillEditor(editor, title) {
    editor.innerHTML = "";
    const re = /\{\{\s*([a-z0-9_]+)\s*\}\}/g;
    let last = 0, m;
    while ((m = re.exec(title)) !== null) {
      if (m.index > last) editor.appendChild(document.createTextNode(title.slice(last, m.index)));
      editor.appendChild(createChip(m[1]));
      last = re.lastIndex;
    }
    if (last < title.length) editor.appendChild(document.createTextNode(title.slice(last)));
  }

  // ô soạn -> chuỗi mẫu
  function serializeEditor(el) {
    let out = "";
    el.childNodes.forEach((node) => {
      if (node.nodeType === 3) {
        out += node.textContent;
      } else if (node.nodeType === 1) {
        if (node.classList.contains("attr-chip")) {
          out += "{{" + node.dataset.key + "}}";
        } else if (node.tagName === "BR") {
          out += "\n";
        } else if (node.tagName === "DIV" || node.tagName === "P") {
          if (out && !out.endsWith("\n")) out += "\n";
          out += serializeEditor(node);
        } else {
          out += serializeEditor(node);
        }
      }
    });
    return out.replace(/ /g, " ");
  }

  function caretRangeAt(x, y) {
    if (document.caretRangeFromPoint) return document.caretRangeFromPoint(x, y);
    if (document.caretPositionFromPoint) {
      const pos = document.caretPositionFromPoint(x, y);
      if (pos) {
        const r = document.createRange();
        r.setStart(pos.offsetNode, pos.offset);
        r.collapse(true);
        return r;
      }
    }
    return null;
  }

  const WORD_CHAR = /[\p{L}\p{N}\p{M}_]/u;

  // Nếu điểm thả rơi giữa một từ ("ví d|ụ") thì dời ra cuối từ đó ("ví dụ|").
  function snapRangeToWordEnd(range) {
    const node = range.startContainer;
    if (node.nodeType !== 3) return range;
    const text = node.textContent;
    let off = range.startOffset;
    const before = off > 0 && WORD_CHAR.test(text[off - 1]);
    const after = off < text.length && WORD_CHAR.test(text[off]);
    if (!(before && after)) return range;
    while (off < text.length && WORD_CHAR.test(text[off])) off++;
    const r = document.createRange();
    r.setStart(node, off);
    r.collapse(true);
    return r;
  }

  // Bảo đảm thẻ luôn cách chữ hai bên đúng một dấu cách ("ví dụ{gia}" -> "ví dụ {gia}").
  function padChipWithSpaces(chip) {
    const prev = chip.previousSibling;
    if (prev && prev.nodeType === 3) {
      if (prev.textContent && !/\s$/.test(prev.textContent)) prev.textContent += " ";
    } else if (prev && prev.nodeType === 1 && prev.classList.contains("attr-chip")) {
      chip.before(document.createTextNode(" "));
    }
    const next = chip.nextSibling;
    if (next && next.nodeType === 3) {
      if (next.textContent && !/^\s/.test(next.textContent)) next.textContent = " " + next.textContent;
    } else if (next && next.nodeType === 1 && next.classList.contains("attr-chip")) {
      chip.after(document.createTextNode(" "));
    }
  }

  // Gộp các đoạn chữ liền nhau và bỏ dấu cách thừa (để lại sau khi kéo thẻ đi chỗ khác).
  function tidyEditor(editor) {
    editor.normalize();
    editor.childNodes.forEach((n) => {
      if (n.nodeType === 3) n.textContent = n.textContent.replace(/[ \u00a0]{2,}/g, " ").replace(/ +\n/g, "\n");
    });
  }

  function insertChipAt(editor, chip, range) {
    const oldParent = chip.parentNode;
    if (range && editor.contains(range.startContainer)) {
      range = snapRangeToWordEnd(range);
      const c = range.startContainer;
      const inChip = (c.nodeType === 1 ? c : c.parentElement).closest(".attr-chip");
      if (inChip && inChip !== chip) inChip.before(chip);
      else if (!inChip) range.insertNode(chip);
    } else {
      editor.appendChild(chip);
    }
    padChipWithSpaces(chip);
    if (oldParent && oldParent !== editor && oldParent.classList && oldParent.classList.contains("tpl-editor")) {
      tidyEditor(oldParent);
    }
    tidyEditor(editor);
    // đặt con trỏ ngay sau thẻ (sau dấu cách) để gõ tiếp
    const sel = window.getSelection();
    const r = document.createRange();
    const next = chip.nextSibling;
    if (next && next.nodeType === 3 && next.textContent.startsWith(" ")) r.setStart(next, 1);
    else r.setStartAfter(chip);
    r.collapse(true);
    sel.removeAllRanges();
    sel.addRange(r);
  }

  /**
   * Một khối mẫu bài đầy đủ: danh sách mẫu, dãy thẻ thông tin, khung xem trước.
   * opts.getName()  -> tên sản phẩm dùng cho {{ten}}
   * opts.getAttrs() -> { khoa: giá trị } đang có
   * opts.createPath -> endpoint POST khi tạo mẫu mới
   * opts.onChange() -> gọi sau khi lưu/xoá (cập nhật danh sách, nhãn sẵn sàng...)
   * opts.deferred   -> true: không tự lưu, chỉ đánh dấu "chưa lưu" (opts.onDirty)
   *                    và lưu hết khi gọi saveAll()
   */
  function createTemplateBlock(root, opts) {
    root.innerHTML = `
      <div class="tpl-list"></div>
      <div class="chip-palette">
        <span class="muted small">Kéo thả thông tin vào mẫu bài (hoặc bấm để chèn vào chỗ con trỏ)</span>
        <div class="palette-chips"></div>
      </div>
      <div class="tpl-preview-box">
        <div class="tpl-preview-text"></div>
        <div class="tpl-preview-foot">
          <span class="muted small preview-meta"></span>
          <button type="button" class="btn sm btn-next">↻ Sinh bản khác</button>
        </div>
      </div>`;
    const list = $(".tpl-list", root);
    const palette = $(".palette-chips", root);
    const previewText = $(".tpl-preview-text", root);
    const previewMeta = $(".preview-meta", root);
    let lastEditor = null;
    let pendingDeletes = [];   // id mẫu đã bỏ, chờ bấm Lưu (chế độ deferred)
    let dragged = null;   // thẻ đang kéo bên trong ô soạn (di chuyển), null = kéo từ dãy thẻ (chép)

    function rows() { return $$(".tpl-row", list); }

    function renderPalette() {
      const keys = ["ten", ...Object.keys(opts.getAttrs() || {}).filter((k) => k !== "ten")];
      palette.innerHTML = keys.map((k) =>
        `<button type="button" class="palette-chip" draggable="true" data-key="${esc(k)}">
           <span class="grip" aria-hidden="true">⋮⋮</span>${esc(tokenLabel(k))}<code>{{${esc(k)}}}</code>
         </button>`).join("");
    }

    function activeRow() {
      return $(".tpl-row.is-active", list) || rows()[0] || null;
    }

    function updateLabels() {
      const all = rows();
      all.forEach((r, i) => {
        const state = r.classList.contains("is-active") ? " · Đang sửa"
          : r.classList.contains("is-collapsed") ? " · Thu gọn (bấm để sửa)" : "";
        $(".tpl-label", r).textContent = `Mẫu ${i + 1}${state}`;
      });
    }

    // Mẫu đang sửa nổi bật, các mẫu khác mờ đi và thu gọn.
    function setActive(row, focus) {
      const all = rows();
      all.forEach((r) => {
        r.classList.toggle("is-active", r === row);
        r.classList.toggle("is-collapsed", r !== row && all.length > 1);
      });
      updateLabels();
      if (row) lastEditor = $(".tpl-editor", row);
      renderPreview();
      if (focus && row) {
        const ed = $(".tpl-editor", row);
        ed.focus();
        const r = document.createRange();
        r.selectNodeContents(ed);
        r.collapse(false);
        const sel = window.getSelection();
        sel.removeAllRanges();
        sel.addRange(r);
      }
    }

    function renderPreview() {
      const all = rows();
      const row = activeRow();
      if (!row) {
        previewText.innerHTML = `<span class="muted">Chưa có mẫu nào.</span>`;
        previewMeta.textContent = "";
        return;
      }
      const previewIdx = all.indexOf(row);
      const title = serializeEditor($(".tpl-editor", row));
      const tags = $(".tpl-hashtags", row).value.trim();
      const attrs = { ...(opts.getAttrs() || {}), ten: opts.getName() || "" };
      const missing = new Set();
      let plain = "", html = "", last = 0, m;
      const re = /\{\{\s*([a-z0-9_]+)\s*\}\}/g;
      while ((m = re.exec(title)) !== null) {
        const seg = title.slice(last, m.index);
        plain += seg; html += esc(seg);
        const v = attrs[m[1]];
        if (v === undefined || v === "") missing.add(m[1]);
        plain += v || "";
        html += `<strong>${esc(v || "")}</strong>`;
        last = re.lastIndex;
      }
      plain += title.slice(last); html += esc(title.slice(last));
      if (tags) { plain += "\n" + tags; html += "\n" + esc(tags); }
      previewText.innerHTML = html +
        (missing.size ? `<span class="warn">⚠ Chưa có giá trị: ${[...missing].map((k) => esc(tokenLabel(k))).join(", ")} — sẽ để trống khi đăng.</span>` : "");
      previewMeta.innerHTML = `Mẫu ${previewIdx + 1}/${all.length} · ${plain.length} ký tự · <b>Chữ đậm</b> = thông tin sản phẩm`;
    }

    function addRow(tpl) {
      const row = document.createElement("div");
      row.className = "tpl-row";
      row.innerHTML = `
        <div class="tpl-row-head"><span class="tpl-label"></span><span class="muted small tpl-meta"></span></div>
        <div class="tpl-editor input" contenteditable="true" role="textbox" aria-multiline="true"
             data-placeholder="Viết câu hoàn chỉnh, ví dụ: Mới ra lò … giá … — kéo thẻ thông tin vào"></div>
        <div class="tpl-row-foot">
          <input class="input tpl-hashtags" placeholder="#hashtag #khac">
          <label class="check small"><input type="checkbox" class="tpl-enabled"> Đang dùng</label>
          <button type="button" class="btn sm danger tpl-del" aria-label="Xoá mẫu">✕</button>
        </div>`;
      const editor = $(".tpl-editor", row);
      const tags = $(".tpl-hashtags", row);
      const enabled = $(".tpl-enabled", row);
      const meta = $(".tpl-meta", row);
      let saved = tpl || null;
      let timer = null, saving = Promise.resolve();

      fillEditor(editor, (tpl && tpl.title) || "");
      tags.value = (tpl && tpl.hashtags) || "";
      enabled.checked = tpl ? !!tpl.enabled : true;

      function syncMeta(state) {
        row.classList.toggle("disabled", !enabled.checked);
        const used = saved ? `đã dùng ${saved.usedCount} lần` : "chưa lưu";
        meta.textContent = (state ? state + " · " : "") + used;
      }
      syncMeta();

      // Gửi mẫu lên backend. Lỗi thì ném ra để người gọi biết.
      async function commit() {
        const title = serializeEditor(editor).trim();
        const num = rows().indexOf(row) + 1;
        if (!title) {
          if (!saved) { row._dirty = false; row.classList.remove("dirty"); return; }   // mẫu mới để trống: bỏ qua
          syncMeta("Mẫu đang trống");
          throw new Error(`Mẫu ${num} đang trống. Viết nội dung hoặc bấm ✕ để xoá mẫu.`);
        }
        const body = { title, hashtags: tags.value, enabled: enabled.checked };
        syncMeta("Đang lưu…");
        try {
          saved = saved
            ? await api(`/api/templates/${saved.id}`, { method: "PUT", body })
            : await api(opts.createPath, { method: "POST", body });
        } catch (e) {
          syncMeta("Lưu lỗi");
          throw new Error(`Mẫu ${num}: ${e.message}`);
        }
        row._dirty = false;
        row.classList.remove("dirty");
        syncMeta("Đã lưu");
      }
      row._commit = commit;

      async function save() {
        try {
          await commit();
          opts.onChange && opts.onChange();
        } catch (e) {
          toast(e.message, "error");
        }
      }
      // Chế độ deferred: chỉ đánh dấu chưa lưu. Còn lại: tự lưu sau 0,8 giây ngừng gõ.
      function scheduleSave() {
        renderPreview();
        row._dirty = true;
        row.classList.add("dirty");
        syncMeta("Chưa lưu");
        if (opts.deferred) {
          opts.onDirty && opts.onDirty();
          return;
        }
        clearTimeout(timer);
        timer = setTimeout(() => { saving = saving.then(save); }, 800);
      }
      row._scheduleSave = scheduleSave;

      editor.addEventListener("input", scheduleSave);
      editor.addEventListener("focus", () => {
        lastEditor = editor;
        if (!row.classList.contains("is-active")) setActive(row);
      });
      // Bấm vào mẫu đang thu gọn thì mở mẫu đó ra để sửa
      row.addEventListener("click", (e) => {
        if (!row.classList.contains("is-collapsed")) return;
        e.preventDefault();
        e.stopPropagation();
        setActive(row, true);
      }, true);
      // Dán chữ thuần, giữ xuống dòng
      editor.addEventListener("paste", (e) => {
        e.preventDefault();
        document.execCommand("insertText", false, (e.clipboardData || window.clipboardData).getData("text/plain"));
      });
      tags.addEventListener("input", scheduleSave);
      enabled.addEventListener("change", scheduleSave);

      $(".tpl-del", row).addEventListener("click", async () => {
        clearTimeout(timer);
        const wasActive = row.classList.contains("is-active");
        const idx = rows().indexOf(row);
        if (saved) {
          if (opts.deferred) {
            if (!confirm("Bỏ mẫu này? Mẫu sẽ bị xoá khi bấm Lưu thông tin sản phẩm.")) return;
            pendingDeletes.push(saved.id);
          } else {
            if (!confirm("Xoá mẫu này?")) return;
            const ok = await run(() => api(`/api/templates/${saved.id}`, { method: "DELETE" }), "Đã xoá mẫu");
            if (ok === undefined) return;
          }
        }
        row.remove();
        const rest = rows();
        if (wasActive && rest.length) setActive(rest[Math.min(idx, rest.length - 1)]);
        else if (rest.length) setActive(activeRow());
        else renderPreview();
        if (opts.deferred) { if (saved) opts.onDirty && opts.onDirty(); }
        else opts.onChange && opts.onChange();
      });

      list.appendChild(row);
      return row;
    }

    // --- Kéo thả / bấm chèn thẻ ---
    palette.addEventListener("click", (e) => {
      const b = e.target.closest(".palette-chip");
      if (!b) return;
      const ar = activeRow();
      const editor = ar ? $(".tpl-editor", ar) : null;
      if (!editor) { toast("Thêm một mẫu trước đã.", "error"); return; }
      const sel = window.getSelection();
      const range = sel.rangeCount ? sel.getRangeAt(0) : null;
      insertChipAt(editor, createChip(b.dataset.key), range);
      editor.closest(".tpl-row")._scheduleSave();
    });
    palette.addEventListener("dragstart", (e) => {
      const b = e.target.closest(".palette-chip");
      if (!b) return;
      dragged = null;
      e.dataTransfer.setData("text/x-kho-key", b.dataset.key);
      e.dataTransfer.setData("text/plain", "{{" + b.dataset.key + "}}");
      e.dataTransfer.effectAllowed = "copy";
    });

    list.addEventListener("click", (e) => {
      const x = e.target.closest(".chip-x");
      if (!x) return;
      const row = x.closest(".tpl-row");
      const editor = x.closest(".tpl-editor");
      x.closest(".attr-chip").remove();
      tidyEditor(editor);
      row._scheduleSave();
    });
    list.addEventListener("dragstart", (e) => {
      const chip = e.target.closest && e.target.closest(".attr-chip");
      if (!chip) return;
      dragged = chip;
      e.dataTransfer.setData("text/x-kho-key", chip.dataset.key);
      e.dataTransfer.setData("text/plain", "{{" + chip.dataset.key + "}}");
      e.dataTransfer.effectAllowed = "move";
      setTimeout(() => chip.classList.add("dragging"), 0);
    });
    list.addEventListener("dragend", () => {
      if (dragged) dragged.classList.remove("dragging");
      dragged = null;
    });
    list.addEventListener("dragover", (e) => {
      const overRow = e.target.closest(".tpl-row");
      if (overRow && overRow.classList.contains("is-collapsed")) setActive(overRow);
      const editor = e.target.closest(".tpl-editor");
      if (!editor) return;
      e.preventDefault();
      e.dataTransfer.dropEffect = dragged ? "move" : "copy";
      editor.classList.add("drop-target");
    });
    list.addEventListener("dragleave", (e) => {
      const editor = e.target.closest(".tpl-editor");
      if (editor) editor.classList.remove("drop-target");
    });
    list.addEventListener("drop", (e) => {
      const editor = e.target.closest(".tpl-editor");
      if (!editor) return;
      e.preventDefault();
      editor.classList.remove("drop-target");
      const key = e.dataTransfer.getData("text/x-kho-key");
      if (!key) return;
      const range = caretRangeAt(e.clientX, e.clientY);
      const fromRow = dragged && dragged.closest(".tpl-row");
      const chip = dragged || createChip(key);
      if (dragged) dragged.classList.remove("dragging");
      insertChipAt(editor, chip, range);
      dragged = null;
      lastEditor = editor;
      const toRow = editor.closest(".tpl-row");
      toRow._scheduleSave();
      if (fromRow && fromRow !== toRow) fromRow._scheduleSave();
    });

    // "Sinh bản khác": chuyển sang mẫu kế tiếp (mẫu đó thành mẫu đang sửa)
    $(".btn-next", root).addEventListener("click", () => {
      const all = rows();
      if (!all.length) return;
      setActive(all[(all.indexOf(activeRow()) + 1) % all.length]);
    });

    return {
      load(templates) {
        list.innerHTML = "";
        lastEditor = null;
        pendingDeletes = [];
        (templates || []).forEach((t) => addRow(t));
        renderPalette();
        if (rows().length) setActive(rows()[0]);
        else renderPreview();
      },
      add() {
        const row = addRow(null);
        setActive(row, true);
      },
      // Lưu mọi thay đổi đang chờ (xoá trước, rồi tới mẫu sửa/mới). Lỗi thì ném ra.
      async saveAll() {
        while (pendingDeletes.length) {
          await api(`/api/templates/${pendingDeletes[0]}`, { method: "DELETE" });
          pendingDeletes.shift();
        }
        for (const r of rows()) {
          if (r._dirty) await r._commit();
        }
      },
      isDirty() { return pendingDeletes.length > 0 || rows().some((r) => r._dirty); },
      refreshAttrs() { renderPalette(); renderPreview(); }
    };
  }

  // Thông tin đang gõ trong bảng (chưa cần lưu) để xem trước ngay
  function liveAttrs() {
    const map = {};
    $$("#attr-rows tr").forEach((tr) => {
      const k = $(".attr-key", tr).value.trim();
      if (KEY_RE.test(k)) map[k] = $(".attr-val", tr).value;
    });
    return map;
  }

  let productTplBlock = null;
  function renderTemplates() {
    if (!productTplBlock) {
      productTplBlock = createTemplateBlock($("#template-list"), {
        getName: () => $("#product-form").elements["name"].value || (current && current.name) || "",
        getAttrs: liveAttrs,
        get createPath() { return `/api/products/${current.id}/templates`; },
        deferred: true,
        onDirty: () => setDirty(true)
      });
    }
    productTplBlock.load(current.templates || []);
  }

  $("#btn-new-template").addEventListener("click", () => productTplBlock && productTplBlock.add());
  $("#attr-rows").addEventListener("input", () => productTplBlock && productTplBlock.refreshAttrs());
  $("#product-form").addEventListener("input", () => productTplBlock && productTplBlock.refreshAttrs());

  // ---------- Ảnh ----------

  function renderAssets() {
    const assets = current.assets || [];
    $("#asset-count").textContent = `— ${assets.filter((a) => a.enabled).length}/${assets.length} đang dùng · viền đỏ = mới dùng gần đây`;
    const grid = $("#asset-grid");
    if (!assets.length) {
      grid.innerHTML = `<p class="muted small">Chưa có ảnh. Tải ảnh lên hoặc nhập từ thư mục.</p>`;
      return;
    }
    grid.innerHTML = assets.map((a, i) => `
      <div class="asset ${a.enabled ? "" : "off"} ${a.usedRecently ? "recent" : ""}" data-id="${a.id}">
        <img src="${esc(a.thumbUrl)}" alt="" data-raw="${esc(a.rawUrl)}" loading="lazy">
        <div class="info">
          <div class="fname" title="${esc(a.fileName)}">${esc(a.fileName)}</div>
          ${a.width || "?"}×${a.height || "?"} · ${fmtBytes(a.bytes)} · dùng ${a.usedCount} lần
        </div>
        <input class="input group-input" value="${esc(a.groupName || "")}" placeholder="Nhóm">
        <div class="actions">
          <button class="btn sm" data-act="left" ${i === 0 ? "disabled" : ""} title="Lên trước">←</button>
          <button class="btn sm" data-act="right" ${i === assets.length - 1 ? "disabled" : ""} title="Ra sau">→</button>
          <button class="btn sm" data-act="toggle">${a.enabled ? "Tắt" : "Bật"}</button>
          <button class="btn sm danger" data-act="delete">Xoá</button>
        </div>
      </div>`).join("");
  }

  $("#asset-grid").addEventListener("click", async (e) => {
    const img = e.target.closest("img[data-raw]");
    if (img) { window.open(img.dataset.raw, "_blank"); return; }
    const btn = e.target.closest("button[data-act]");
    if (!btn) return;
    const id = Number(btn.closest(".asset").dataset.id);
    const assets = current.assets;
    const idx = assets.findIndex((a) => a.id === id);
    const a = assets[idx];

    if (btn.dataset.act === "toggle") {
      const r = await run(() => api(`/api/assets/${id}`, { method: "PUT", body: { enabled: !a.enabled } }));
      if (r) refreshAssets();
    } else if (btn.dataset.act === "delete") {
      if (!confirm(`Xoá ảnh ${a.fileName}?`)) return;
      const ok = await run(() => api(`/api/assets/${id}`, { method: "DELETE" }), "Đã xoá ảnh");
      if (ok !== undefined) refreshAssets();
    } else {
      const to = btn.dataset.act === "left" ? idx - 1 : idx + 1;
      const ids = assets.map((x) => x.id);
      [ids[idx], ids[to]] = [ids[to], ids[idx]];
      const ok = await run(() => api(`/api/products/${current.id}/assets/order`, { method: "PUT", body: { assetIds: ids } }));
      if (ok !== undefined) refreshAssets();
    }
  });

  $("#asset-grid").addEventListener("change", async (e) => {
    if (!e.target.classList.contains("group-input")) return;
    const id = Number(e.target.closest(".asset").dataset.id);
    await run(() => api(`/api/assets/${id}`, { method: "PUT", body: { groupName: e.target.value } }), "Đã đổi nhóm");
  });

  function showImportResult(r) {
    const box = $("#upload-result");
    const parts = [`<b>Đã thêm ${r.added.length} ảnh.</b>`];
    if (r.duplicates.length) {
      parts.push(`<div class="dup">Trùng ${r.duplicates.length}: ${r.duplicates.map((d) => esc(d.fileName)).join(", ")}</div>`);
    }
    if (r.rejected.length) {
      parts.push(`<div class="bad">Bị từ chối ${r.rejected.length}: ${r.rejected.map((d) => esc(d.fileName) + " (" + esc(d.reason) + ")").join(", ")}</div>`);
    }
    box.innerHTML = parts.join("");
    box.classList.remove("hidden");
  }

  // --- Hộp thêm ảnh: chọn từ máy hoặc kéo thả ---
  let pickedFiles = [];

  function openUploadModal(files) {
    if (!current) return;
    pickedFiles = [];
    $("#upload-product-name").textContent = current.name;
    $("#upload-result").classList.add("hidden");
    $("#upload-files").value = "";
    renderPicked();
    $("#upload-modal").classList.remove("hidden");
    if (files && files.length) addPicked(files);
  }

  function closeUploadModal() {
    $("#upload-modal").classList.add("hidden");
    pickedFiles.forEach((p) => URL.revokeObjectURL(p.url));
    pickedFiles = [];
  }

  function addPicked(fileList) {
    const files = Array.from(fileList || []);
    const images = files.filter((f) => f.type.startsWith("image/"));
    const skipped = files.length - images.length;
    images.forEach((f) => {
      if (!pickedFiles.some((p) => p.file.name === f.name && p.file.size === f.size)) {
        pickedFiles.push({ file: f, url: URL.createObjectURL(f) });
      }
    });
    if (skipped) toast(`Bỏ qua ${skipped} file không phải ảnh.`, "error");
    renderPicked();
  }

  function renderPicked() {
    const grid = $("#upload-picked");
    grid.innerHTML = pickedFiles.map((p, i) => `
      <div class="picked">
        <img src="${p.url}" alt="">
        <button type="button" class="picked-x" data-i="${i}" aria-label="Bỏ ảnh này">✕</button>
        <span class="picked-name" title="${esc(p.file.name)}">${esc(p.file.name)}</span>
      </div>`).join("");
    const total = pickedFiles.reduce((n, p) => n + p.file.size, 0);
    $("#upload-summary").textContent = pickedFiles.length ? `${pickedFiles.length} ảnh · ${fmtBytes(total)}` : "";
    $("#btn-do-upload").disabled = !pickedFiles.length;
    $("#btn-do-upload").textContent = pickedFiles.length ? `Tải lên ${pickedFiles.length} ảnh` : "Tải lên";
  }

  $("#upload-picked").addEventListener("click", (e) => {
    const x = e.target.closest(".picked-x");
    if (!x) return;
    const [p] = pickedFiles.splice(Number(x.dataset.i), 1);
    URL.revokeObjectURL(p.url);
    renderPicked();
  });

  $("#btn-open-upload").addEventListener("click", () => openUploadModal());
  $("#btn-close-upload").addEventListener("click", closeUploadModal);
  $("#btn-cancel-upload").addEventListener("click", closeUploadModal);
  $("#upload-modal").addEventListener("click", (e) => { if (e.target.id === "upload-modal") closeUploadModal(); });
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && !$("#upload-modal").classList.contains("hidden")) closeUploadModal();
  });
  $("#upload-files").addEventListener("change", (e) => { addPicked(e.target.files); e.target.value = ""; });

  const dropZone = $("#drop-zone");
  ["dragenter", "dragover"].forEach((ev) => dropZone.addEventListener(ev, (e) => {
    e.preventDefault();
    dropZone.classList.add("over");
  }));
  ["dragleave", "drop"].forEach((ev) => dropZone.addEventListener(ev, () => dropZone.classList.remove("over")));
  dropZone.addEventListener("drop", (e) => {
    e.preventDefault();
    addPicked(e.dataTransfer.files);
  });

  // Kéo ảnh từ máy thả thẳng vào khối Ảnh cũng mở hộp, có sẵn ảnh vừa thả
  const assetCard = $("#asset-grid").closest(".card");
  assetCard.addEventListener("dragover", (e) => {
    if (e.dataTransfer && Array.from(e.dataTransfer.types).includes("Files")) {
      e.preventDefault();
      assetCard.classList.add("drop-over");
    }
  });
  assetCard.addEventListener("dragleave", (e) => {
    if (!assetCard.contains(e.relatedTarget)) assetCard.classList.remove("drop-over");
  });
  assetCard.addEventListener("drop", (e) => {
    if (!e.dataTransfer || !e.dataTransfer.files.length) return;
    e.preventDefault();
    assetCard.classList.remove("drop-over");
    openUploadModal(e.dataTransfer.files);
  });

  $("#btn-do-upload").addEventListener("click", async () => {
    if (!pickedFiles.length) return;
    const btn = $("#btn-do-upload");
    const form = new FormData();
    pickedFiles.forEach((p) => form.append("files", p.file));
    const g = $("#upload-group").value.trim();
    if (g) form.append("groupName", g);
    btn.disabled = true;
    btn.textContent = "Đang tải lên...";
    const r = await withLoading(`Đang tải lên ${pickedFiles.length} ảnh...`,
      () => run(() => api(`/api/products/${current.id}/assets`, { method: "POST", form })));
    if (r) {
      pickedFiles.forEach((p) => URL.revokeObjectURL(p.url));
      pickedFiles = [];
      renderPicked();
      showImportResult(r);
      refreshAssets();
      if (!r.duplicates.length && !r.rejected.length) {
        toast(`Đã thêm ${r.added.length} ảnh`, "ok");
        closeUploadModal();
      }
    } else {
      renderPicked();
    }
  });

  $("#btn-import").addEventListener("click", async () => {
    const path = $("#import-path").value.trim();
    if (!path) { toast("Nhập đường dẫn thư mục trước.", "error"); return; }
    const r = await withLoading("Đang nhập ảnh từ thư mục...", () => run(() => api("/api/assets/import-folder", {
      method: "POST",
      body: { productId: current.id, path, groupName: $("#upload-group").value.trim() || null }
    })));
    if (r) { showImportResult(r); refreshAssets(); }
  });

  // ---------- Mẫu dùng chung ----------

  let sharedBlock = null;
  let sharedPreviewProduct = null;   // chi tiết sản phẩm dùng để xem trước mẫu chung

  async function pickSharedPreviewProduct() {
    const id = Number($("#shared-preview-product").value) || null;
    sharedPreviewProduct = id ? await run(() => api(`/api/products/${id}`)) : null;
    if (sharedBlock) sharedBlock.refreshAttrs();
  }

  async function loadShared() {
    let sel = $("#shared-preview-product");
    if (!sel) {
      const wrap = document.createElement("div");
      wrap.className = "row-actions";
      wrap.style.marginBottom = "12px";
      wrap.innerHTML = `<span class="muted small">Xem trước và lấy thẻ thông tin từ sản phẩm:</span>
        <select id="shared-preview-product" class="input" style="width:auto"></select>`;
      $("#shared-list").before(wrap);
      sel = $("#shared-preview-product");
      sel.addEventListener("change", pickSharedPreviewProduct);
    }
    const prev = sel.value;
    sel.innerHTML = products.length
      ? products.map((p) => `<option value="${p.id}">${esc(p.name)}</option>`).join("")
      : `<option value="">(chưa có sản phẩm)</option>`;
    if (prev && products.some((p) => String(p.id) === prev)) sel.value = prev;

    if (!sharedBlock) {
      sharedBlock = createTemplateBlock($("#shared-list"), {
        getName: () => (sharedPreviewProduct && sharedPreviewProduct.name) || "",
        getAttrs: () => (sharedPreviewProduct && sharedPreviewProduct.attributes) || {},
        createPath: "/api/templates",
        onChange: () => loadProducts()
      });
    }
    await pickSharedPreviewProduct();
    const list = await run(() => api("/api/templates/shared"));
    if (list) sharedBlock.load(list);
  }

  $("#btn-new-shared").addEventListener("click", () => sharedBlock && sharedBlock.add());

  // ---------- Cài đặt ----------

  const NUM_KEYS = ["defaultImageCount", "warnImageCount", "maxImageCount",
    "noRepeatAssetDays", "noRepeatTemplateDays", "resizeWidth", "jpegQuality",
    "groupDelayMinSec", "groupDelayMaxSec", "groupDailyLimit"];

  function fillSettings(s) {
    const f = $("#settings-form");
    NUM_KEYS.forEach((k) => { f[k].value = s[k] ?? ""; });
    f.watermarkEnabled.checked = !!s.watermarkEnabled;
    f.watermarkText.value = s.watermarkText || "";
    f.watermarkPosition.value = s.watermarkPosition || "BOTTOM_RIGHT";
    const st = s.stats || {};
    $("#settings-info").innerHTML = `
      Thư mục ảnh: <code>${esc(s.imageRoot)}</code><br>
      Thư mục backup: <code>${esc(s.backupDir)}</code><br>
      Sao lưu gần nhất: ${fmtDate(s.lastBackupAt)}<br>
      ${st.productCount ?? "?"} sản phẩm · ${st.assetCount ?? "?"} ảnh · ${fmtBytes(st.diskBytes)} trên đĩa`;
  }

  async function loadSettings() {
    const s = await run(() => api("/api/settings"));
    if (s) fillSettings(s);
    const sel = await run(() => api("/api/selectors"));
    if (sel) $("#selectors-json").value = JSON.stringify(sel, null, 2);
  }

  $("#settings-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const f = e.target;
    const body = {};
    NUM_KEYS.forEach((k) => { if (f[k].value !== "") body[k] = Number(f[k].value); });
    body.watermarkEnabled = f.watermarkEnabled.checked;
    body.watermarkText = f.watermarkText.value;
    body.watermarkPosition = f.watermarkPosition.value;
    const s = await withLoading("Đang lưu cài đặt...", () => run(() => api("/api/settings", { method: "PUT", body }), "Đã lưu cài đặt"));
    if (s) fillSettings(s);
  });

  $("#btn-backup").addEventListener("click", async (e) => {
    e.target.disabled = true;
    $("#backup-msg").textContent = "Đang sao lưu...";
    const r = await withLoading("Đang sao lưu...", () => run(() => api("/api/backup", { method: "POST" })));
    e.target.disabled = false;
    $("#backup-msg").textContent = r ? `Xong: ${r.file} (${fmtBytes(r.bytes)})` : "";
    if (r) loadSettings();
  });

  $("#btn-save-selectors").addEventListener("click", async () => {
    let obj;
    try { obj = JSON.parse($("#selectors-json").value || "{}"); } catch (err) {
      toast("JSON không hợp lệ: " + err.message, "error");
      return;
    }
    await run(() => api("/api/selectors", { method: "PUT", body: obj }), "Đã lưu selector. Tải lại extension để áp dụng.");
  });

  // ---------- Nhóm Facebook ----------

  let fbGroups = [];
  let groupQuotaText = "";

  function shownGroups() {
    const q = $("#groups-search").value.trim().toLowerCase();
    const f = $("#groups-filter").value;
    return fbGroups.filter((g) =>
      (!q || (g.name + " " + (g.fbName || "")).toLowerCase().includes(q)) &&
      (!f || (f === "on" ? g.enabled : !g.enabled)));
  }

  function renderGroups() {
    const rows = shownGroups();
    $("#groups-empty").classList.toggle("hidden", fbGroups.length > 0);
    $("#group-rows").innerHTML = rows.map((g) => `
      <tr data-id="${g.id}" class="${g.enabled ? "" : "off"}">
        <td><input type="checkbox" class="g-enabled" ${g.enabled ? "checked" : ""} aria-label="Bật nhóm"></td>
        <td><input class="input g-name" value="${esc(g.name)}" maxlength="300"></td>
        <td class="small"><a href="${esc(g.url)}" target="_blank" rel="noopener">${esc(g.fbName || g.fbKey)}</a></td>
        <td class="num">${g.postCount}</td>
        <td class="small">${fmtDate(g.lastPostedAt)}</td>
        <td class="small">${fmtDate(g.lastSeenAt)}</td>
        <td><button class="btn sm danger g-del" title="Chỉ bỏ khỏi danh sách, không rời nhóm trên Facebook">Bỏ</button></td>
      </tr>`).join("");
    const on = fbGroups.filter((g) => g.enabled).length;
    $("#groups-quota-info").textContent = [`${fbGroups.length} nhóm · ${on} đang bật`, groupQuotaText]
      .filter(Boolean).join(" · ");
  }

  async function loadGroups() {
    const [list, quota] = await withLoading("Đang tải nhóm...", () => Promise.all([
      run(() => api("/api/groups")),
      run(() => api("/api/groups/quota"))
    ]));
    if (list) fbGroups = list;
    if (quota) {
      groupQuotaText = `Hôm nay đã đăng ${quota.usedToday}/${quota.dailyLimit} · nghỉ ${quota.delayMinSec}–${quota.delayMaxSec} giây giữa hai nhóm (sửa ở tab Cài đặt)`;
    }
    renderGroups();
  }

  async function patchGroup(id, body) {
    const updated = await run(() => api(`/api/groups/${id}`, { method: "PUT", body }));
    if (updated) {
      fbGroups = fbGroups.map((g) => (g.id === id ? updated : g));
    }
    renderGroups();
    return updated;
  }

  $("#group-rows").addEventListener("change", async (e) => {
    const tr = e.target.closest("tr[data-id]");
    if (!tr) return;
    const id = Number(tr.dataset.id);
    if (e.target.classList.contains("g-enabled")) {
      await patchGroup(id, { enabled: e.target.checked });
    } else if (e.target.classList.contains("g-name")) {
      const name = e.target.value.trim();
      if (!name) { toast("Tên không được để trống", "error"); renderGroups(); return; }
      if (await patchGroup(id, { name })) toast("Đã lưu tên nhóm", "ok");
    }
  });

  $("#group-rows").addEventListener("click", async (e) => {
    if (!e.target.classList.contains("g-del")) return;
    const id = Number(e.target.closest("tr").dataset.id);
    const g = fbGroups.find((x) => x.id === id);
    if (!confirm(`Bỏ "${g ? g.name : id}" khỏi danh sách? (Không rời nhóm trên Facebook. Lần quét sau nhóm sẽ quay lại ở trạng thái Tắt.)`)) return;
    const ok = await run(() => api(`/api/groups/${id}`, { method: "DELETE" }).then(() => true), "Đã bỏ khỏi danh sách");
    if (ok) { fbGroups = fbGroups.filter((x) => x.id !== id); renderGroups(); }
  });

  async function setShownEnabled(enabled) {
    const targets = shownGroups().filter((g) => g.enabled !== enabled);
    if (!targets.length) return;
    await withLoading(`Đang ${enabled ? "bật" : "tắt"} ${targets.length} nhóm...`, async () => {
      for (const g of targets) {
        const u = await run(() => api(`/api/groups/${g.id}`, { method: "PUT", body: { enabled } }));
        if (u) fbGroups = fbGroups.map((x) => (x.id === u.id ? u : x));
      }
    });
    renderGroups();
  }

  $("#groups-search").addEventListener("input", renderGroups);
  $("#groups-filter").addEventListener("change", renderGroups);
  $("#btn-groups-enable-shown").addEventListener("click", () => setShownEnabled(true));
  $("#btn-groups-disable-shown").addEventListener("click", () => setShownEnabled(false));

  // ---------- Khởi động ----------

  loadHealth();
  // Popup mở thẳng tab nhóm bằng địa chỉ /#groups
  if (location.hash === "#groups") {
    const tabBtn = $('.tab[data-tab="groups"]');
    if (tabBtn) tabBtn.click();
  }
  loadProducts().then(() => {
    const id = Number(new URLSearchParams(location.search).get("product"));
    if (id) openProduct(id);
  });
})();
