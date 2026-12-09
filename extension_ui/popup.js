(() => {
  // Ảnh giữ chỗ dạng SVG nội tuyến — hoạt động cả khi không có mạng
  const PLACEHOLDER =
    "data:image/svg+xml;utf8," +
    encodeURIComponent(
      '<svg xmlns="http://www.w3.org/2000/svg" width="80" height="80">' +
      '<rect width="80" height="80" fill="#e5e7eb"/>' +
      '<text x="40" y="45" font-size="11" fill="#9ca3af" text-anchor="middle">ảnh</text></svg>'
    );

  // Dữ liệu mẫu để thử giao diện khi backend chưa chạy
  const FALLBACK_PRODUCTS = [
    { id: 1, name: "Cơm gà xối mỡ", lastUsedLabel: "hôm qua", assetCount: 0, thumbUrl: "" },
    { id: 2, name: "Bún thịt nướng", lastUsedLabel: "3 ngày trước", assetCount: 0, thumbUrl: "" }
  ];

  let backendUrl = ENV.BACKEND_URL.replace(/\/$/, "");
  let connected = false;
  let products = [];
  let filteredProducts = [];
  let activeIdx = 0;

  let serverSettings = null;   // từ GET /api/settings, có thể null khi offline
  let currentProduct = null;   // { id, name }
  let draft = null;            // { templateId, variants[], selected[], pool[], imageTarget }
  let variantIdx = 0;
  let productAttrs = {};       // thông tin sản phẩm (attributes) đang có trên backend

  // DOM
  const connDot = document.getElementById("conn-dot");
  const connLabel = document.getElementById("conn-label");
  const connErrorBar = document.getElementById("conn-error-bar");
  const errBackendUrl = document.getElementById("err-backend-url");

  const viewList = document.getElementById("view-list");
  const viewDetail = document.getElementById("view-detail");
  const viewFilled = document.getElementById("view-filled");
  const viewError = document.getElementById("view-error");

  const searchInput = document.getElementById("popup-search");
  const productListEl = document.getElementById("popup-product-list");

  const selectedTitleEl = document.getElementById("selected-title");
  const editableTextEl = document.getElementById("popup-editable-text");
  const photoCounterEl = document.getElementById("photo-counter");
  const selectedPhotosGrid = document.getElementById("selected-photos-grid");
  const poolCountLabel = document.getElementById("pool-count-label");
  const poolPhotosGrid = document.getElementById("pool-photos-grid");
  const uploadProgressText = document.getElementById("upload-progress-text");
  const filledHintText = document.getElementById("filled-hint-text");

  // ---------- Tiện ích ----------

  function showView(target) {
    [viewList, viewDetail, viewFilled, viewError].forEach((v) => v.classList.add("hidden"));
    target.classList.remove("hidden");
  }

  function escapeHtml(str) {
    return String(str || "")
      .replace(/&/g, "&amp;").replace(/</g, "&lt;")
      .replace(/>/g, "&gt;").replace(/"/g, "&quot;");
  }

  // Backend trả đường dẫn tương đối (/api/assets/12/raw) — ghép với backendUrl
  function absUrl(u) {
    if (!u) return "";
    if (/^(https?:|data:|blob:)/.test(u)) return u;
    return backendUrl + (u.startsWith("/") ? u : "/" + u);
  }

  function thumbOf(img) {
    return absUrl(img && (img.thumbUrl || img.rawUrl || img.url)) || PLACEHOLDER;
  }

  async function apiFetch(path, options = {}) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), ENV.REQUEST_TIMEOUT_MS || 4000);
    try {
      const res = await fetch(backendUrl + path, {
        signal: controller.signal,
        headers: { "Accept": "application/json", ...(options.headers || {}) },
        ...options
      });
      return res;
    } finally {
      clearTimeout(timer);
    }
  }

  function updateConnectionUI(isOk) {
    connected = isOk;
    connDot.className = "conn-dot" + (isOk ? "" : " offline");
    connLabel.textContent = isOk ? "Đã nối" : "Mất kết nối";
    errBackendUrl.textContent = backendUrl;
    connErrorBar.classList.toggle("hidden", isOk);
  }

  function imageTarget() {
    return (draft && draft.imageTarget)
        || (serverSettings && serverSettings.defaultImageCount)
        || ENV.DEFAULT_IMAGE_TARGET || 4;
  }

  // Giá trị trong màn Cài đặt phải có hiệu lực thật ở popup,
  // nên ưu tiên server rồi mới tới config.js.
  function maxImages() {
    return (serverSettings && serverSettings.maxImageCount) || ENV.MAX_IMAGE_COUNT || 10;
  }

  function warnAt() {
    return (serverSettings && serverSettings.warnImageCount) || ENV.WARN_IMAGE_COUNT || 6;
  }

  async function fetchSettings() {
    try {
      const res = await apiFetch(ENV.ENDPOINTS.SETTINGS);
      serverSettings = res.ok ? await res.json() : null;
    } catch (_) {
      serverSettings = null;
    }
  }

  // ---------- Nạp dữ liệu ----------

  async function loadConfig() {
    // Địa chỉ backend chỉ lấy từ config.js. Xoá giá trị cũ từng lưu ở màn ⚙
    // (bản trước) để nó không ghi đè config.js nữa.
    backendUrl = ENV.BACKEND_URL.replace(/\/$/, "");
    try { await chrome.storage.local.remove("BACKEND_URL"); } catch (_) {}
  }

  async function fetchProducts() {
    try {
      const res = await apiFetch(`${ENV.ENDPOINTS.PRODUCTS}?status=READY`);
      if (!res.ok) throw new Error("HTTP " + res.status);
      const data = await res.json();
      products = Array.isArray(data) ? data : (data.items || []);
      updateConnectionUI(true);
    } catch (err) {
      updateConnectionUI(false);
      products = JSON.parse(JSON.stringify(FALLBACK_PRODUCTS));
    }
    filteredProducts = [...products];
    activeIdx = 0;
    renderProductList();
  }

  function renderProductList() {
    productListEl.innerHTML = "";

    if (filteredProducts.length === 0) {
      productListEl.innerHTML =
        `<div class="empty-hint">Không tìm thấy sản phẩm phù hợp.</div>`;
      return;
    }

    filteredProducts.forEach((item, idx) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "popup-item";
      btn.setAttribute("role", "option");
      btn.setAttribute("aria-selected", idx === activeIdx ? "true" : "false");

      const count = item.assetCount ?? 0;
      const lastUsed = item.lastPostedLabel || item.lastUsedLabel || "chưa đăng";

      btn.innerHTML = `
        <img src="${absUrl(item.thumbUrl) || PLACEHOLDER}" alt="${escapeHtml(item.name)}">
        <div class="item-info">
          <span class="item-title">${escapeHtml(item.name)}</span>
          <span class="item-meta tabular-nums">${count} ảnh · ${escapeHtml(lastUsed)}</span>
        </div>`;

      btn.addEventListener("click", () => {
        activeIdx = idx;
        openProductDetail(item);
      });

      productListEl.appendChild(btn);
    });
  }

  function updateListSelection() {
    productListEl.querySelectorAll(".popup-item").forEach((el, idx) => {
      el.setAttribute("aria-selected", idx === activeIdx ? "true" : "false");
      if (idx === activeIdx) el.scrollIntoView({ block: "nearest" });
    });
  }

  // ---------- Bản nháp ----------

  async function openProductDetail(item) {
    currentProduct = { id: item.id, name: item.name };
    selectedTitleEl.textContent = item.name;
    variantIdx = 0;
    draft = null;

    editableTextEl.value = "Đang lấy nội dung...";
    selectedPhotosGrid.innerHTML = "";
    poolPhotosGrid.innerHTML = "";
    showView(viewDetail);

    try {
      const res = await apiFetch(`${ENV.ENDPOINTS.DRAFT}?productId=${encodeURIComponent(item.id)}`);
      if (!res.ok) throw new Error("HTTP " + res.status);
      const d = await res.json();

      draft = {
        templateId: d.templateId ?? null,
        variants: Array.isArray(d.variants) && d.variants.length
          ? d.variants
          : [[d.text, d.hashtags].filter(Boolean).join("\n")],
        selected: d.selected || [],
        pool: d.pool || [],
        imageTarget: d.imageTarget || ENV.DEFAULT_IMAGE_TARGET
      };
      updateConnectionUI(true);
    } catch (err) {
      updateConnectionUI(false);
      draft = {
        templateId: null,
        variants: [item.name],
        selected: [],
        pool: [],
        imageTarget: ENV.DEFAULT_IMAGE_TARGET
      };
    }

    editableTextEl.value = draft.variants[0] || item.name;
    renderDetailPhotos();
    loadProductAttrs(item.id);
  }

  // ---------- Thông tin sản phẩm (sửa tạm trong popup) ----------
  //
  // Sửa ô nào thì chỉ áp cho BÀI NÀY: nội dung được dựng lại ngay tại popup,
  // không gọi server. Chỉ khi bấm "Lưu vào kho" mới PUT lên backend để lần sau
  // mở lại vẫn thấy giá trị mới.

  const attrPanel = document.getElementById("attr-panel");
  const attrFields = document.getElementById("attr-fields");
  const attrMsg = document.getElementById("attr-msg");
  const btnSaveAttrs = document.getElementById("btn-save-attrs");
  const btnResetAttrs = document.getElementById("btn-reset-attrs");

  let rawTemplates = [];    // mẫu dùng được cho sản phẩm (riêng + chung), đã sắp như backend
  let tempAttrs = {};       // giá trị đang dùng cho bài này
  let variantTemplateIds = null;  // templateId của từng bản khi nội dung dựng tại popup

  const ATTR_LABELS = { gia: "Giá", khau_phan: "Khẩu phần", khu_vuc: "Khu vực", so_luong: "Số lượng" };
  function attrLabel(key) {
    if (ATTR_LABELS[key]) return ATTR_LABELS[key];
    const s = key.replace(/_/g, " ");
    return s.charAt(0).toUpperCase() + s.slice(1);
  }

  function setAttrMsg(text, kind = "hint") {
    attrMsg.className = "attr-msg " + kind;
    attrMsg.textContent = text;
  }

  function attrsChanged() {
    return Object.keys(tempAttrs).some((k) => (tempAttrs[k] ?? "") !== (productAttrs[k] ?? ""));
  }

  function syncAttrButtons() {
    const changed = attrsChanged();
    btnSaveAttrs.disabled = !changed;
    btnResetAttrs.classList.toggle("hidden", !changed);
    if (changed) setAttrMsg("Đang dùng tạm cho bài này.", "hint");
  }

  // --- Dựng nội dung tại popup, cùng thứ tự với backend: che placeholder -> Spintax -> điền ---
  function spin(text) {
    let s = text, guard = 0;
    while (guard++ < 10000) {
      const close = s.indexOf("}");
      if (close < 0) break;
      const open = s.lastIndexOf("{", close);
      if (open < 0) break;
      const opts = s.slice(open + 1, close).split("|");
      s = s.slice(0, open) + opts[Math.floor(Math.random() * opts.length)] + s.slice(close + 1);
    }
    return s;
  }

  function renderTemplate(t, name, attrs) {
    const keys = [];
    const masked = (t.title || "").replace(/\{\{\s*([a-z0-9_]+)\s*\}\}/g, (_, k) => {
      keys.push(k);
      return "\u0000" + (keys.length - 1) + "\u0000";
    });
    let text = spin(masked).replace(/\u0000(\d+)\u0000/g, (_, i) => {
      const k = keys[Number(i)];
      return k === "ten" ? (name || "") : (attrs[k] ?? "");
    }).trim();
    const tags = (t.hashtags || "").trim();
    if (tags) text = text ? text + "\n" + tags : tags;
    return text;
  }

  function pickTemplates() {
    const usable = rawTemplates.filter((t) => t.enabled);
    const days = (serverSettings && serverSettings.noRepeatTemplateDays) || 0;
    const cutoff = Date.now() - days * 86400000;
    const fresh = usable.filter((t) => !t.lastUsedAt || new Date(t.lastUsedAt).getTime() < cutoff);
    return (fresh.length ? fresh : usable).slice(0, 3);
  }

  function rebuildVariantsLocally() {
    if (!draft || !currentProduct) return;
    const picked = pickTemplates();
    if (!picked.length) return;
    const curTemplateId = variantTemplateIds ? variantTemplateIds[variantIdx] : draft.templateId;
    draft.variants = picked.map((t) => renderTemplate(t, currentProduct.name, tempAttrs));
    variantTemplateIds = picked.map((t) => t.id);
    const keep = variantTemplateIds.indexOf(curTemplateId);
    variantIdx = keep >= 0 ? keep : 0;
    draft.templateId = variantTemplateIds[variantIdx];
    editableTextEl.value = draft.variants[variantIdx];
  }

  async function loadProductAttrs(productId) {
    productAttrs = {};
    tempAttrs = {};
    rawTemplates = [];
    variantTemplateIds = null;
    attrFields.innerHTML = "";
    attrPanel.classList.add("hidden");
    let d, shared = [];
    try {
      const [res, sres] = await Promise.all([
        apiFetch(`${ENV.ENDPOINTS.PRODUCTS}/${encodeURIComponent(productId)}`),
        apiFetch("/api/templates/shared")
      ]);
      if (!res.ok) return;
      d = await res.json();
      if (sres.ok) shared = await sres.json();
    } catch (_) {
      return;
    }
    if (!currentProduct || currentProduct.id !== productId) return; // đã chuyển sản phẩm khác

    productAttrs = d.attributes || {};
    tempAttrs = { ...productAttrs };
    const ts = (x) => (x.lastUsedAt ? new Date(x.lastUsedAt).getTime() : -Infinity);
    rawTemplates = [...(d.templates || []), ...(Array.isArray(shared) ? shared : [])]
      .sort((a, b) => (a.usedCount - b.usedCount) || (ts(a) - ts(b)));

    const keys = Object.keys(productAttrs);
    if (!keys.length) return;
    document.getElementById("attr-count").textContent = `(${keys.length})`;
    keys.forEach((k) => {
      const label = document.createElement("label");
      label.innerHTML = `<span title="{{${escapeHtml(k)}}}">${escapeHtml(attrLabel(k))}</span>`;
      const input = document.createElement("input");
      input.dataset.key = k;
      input.value = productAttrs[k] ?? "";
      input.addEventListener("input", () => {
        tempAttrs[k] = input.value;
        input.classList.toggle("changed", input.value !== (productAttrs[k] ?? ""));
        rebuildVariantsLocally();
        syncAttrButtons();
      });
      label.appendChild(input);
      attrFields.appendChild(label);
    });
    setAttrMsg("Sửa ở đây chỉ áp cho bài này. Bấm Lưu vào kho để giữ cho lần sau.");
    syncAttrButtons();
    attrPanel.classList.remove("hidden");
  }

  btnResetAttrs.addEventListener("click", () => {
    tempAttrs = { ...productAttrs };
    attrFields.querySelectorAll("input[data-key]").forEach((i) => {
      i.value = productAttrs[i.dataset.key] ?? "";
      i.classList.remove("changed");
    });
    rebuildVariantsLocally();
    syncAttrButtons();
    setAttrMsg("Đã trả về giá trị trong kho.");
  });

  btnSaveAttrs.addEventListener("click", async () => {
    if (!currentProduct) return;
    const productId = currentProduct.id;
    setAttrMsg("Đang lưu...");
    btnSaveAttrs.disabled = true;
    try {
      const res = await apiFetch(`${ENV.ENDPOINTS.PRODUCTS}/${encodeURIComponent(productId)}/attributes`, {
        method: "PUT",
        headers: { "Content-Type": "application/json", "Accept": "application/json" },
        body: JSON.stringify({ ...productAttrs, ...tempAttrs })
      });
      if (!res.ok) {
        let msg = "Lưu lỗi (HTTP " + res.status + ")";
        try { const e = await res.json(); if (e.message) msg = e.message; } catch (_) {}
        throw new Error(msg);
      }
      productAttrs = await res.json();
      attrFields.querySelectorAll("input.changed").forEach((i) => i.classList.remove("changed"));
      syncAttrButtons();
      setAttrMsg("✓ Đã lưu vào kho", "ok");
    } catch (err) {
      syncAttrButtons();
      setAttrMsg(err.message || "Không lưu được", "err");
    }
  });


  function renderDetailPhotos() {
    if (!draft) return;

    const sel = draft.selected;
    const pool = draft.pool;
    const target = imageTarget();
    const warnLimit = warnAt();

    photoCounterEl.textContent = `${sel.length}/${target} ảnh`;
    photoCounterEl.classList.remove("counter-ok", "counter-low", "counter-warn");
    if (sel.length >= warnLimit) {
      photoCounterEl.classList.add("counter-warn");
      photoCounterEl.textContent += " · nhiều ảnh sẽ tải lâu";
    } else if (sel.length < target) {
      photoCounterEl.classList.add("counter-low");
    } else {
      photoCounterEl.classList.add("counter-ok");
    }

    selectedPhotosGrid.innerHTML = "";
    sel.forEach((img, idx) => {
      const card = document.createElement("div");
      card.className = "sel-photo";
      card.innerHTML = `
        <img src="${thumbOf(img)}" alt="Ảnh ${idx + 1}">
        <span class="photo-badge">${idx + 1}</span>
        <div class="photo-actions">
          <button type="button" title="Đổi ảnh này" class="mini-btn btn-swap">↻</button>
          <button type="button" title="Bỏ ảnh" class="mini-btn danger btn-drop">✕</button>
        </div>`;

      // Đổi 1 ảnh: lấy ảnh ĐẦU pool vì backend đã sắp pool theo ưu tiên ít dùng nhất
      card.querySelector(".btn-swap").addEventListener("click", () => {
        if (pool.length === 0) return;
        const replacement = pool.shift();
        pool.push(img);
        sel[idx] = replacement;
        renderDetailPhotos();
      });

      card.querySelector(".btn-drop").addEventListener("click", () => {
        pool.unshift(sel.splice(idx, 1)[0]);
        renderDetailPhotos();
      });

      selectedPhotosGrid.appendChild(card);
    });

    poolCountLabel.textContent = `Ảnh khác (${pool.length})`;
    poolPhotosGrid.innerHTML = "";

    if (pool.length === 0 && sel.length > 0) {
      poolPhotosGrid.innerHTML = `<span class="empty-hint">Hết ảnh để thay.</span>`;
    }

    pool.slice(0, 9).forEach((img, pIdx) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "pool-btn";
      btn.title = "Thêm ảnh vào bài";
      btn.innerHTML = `<img src="${thumbOf(img)}" alt="Ảnh khác ${pIdx + 1}"><span>+</span>`;

      btn.addEventListener("click", () => {
        // Cho phép thêm vượt mục tiêu, chỉ chặn ở MAX_IMAGE_COUNT
        if (sel.length >= maxImages()) return;
        sel.push(pool.splice(pIdx, 1)[0]);
        renderDetailPhotos();
      });

      poolPhotosGrid.appendChild(btn);
    });
  }

  // ---------- Sự kiện ----------

  searchInput.addEventListener("input", () => {
    const q = searchInput.value.trim().toLowerCase();
    filteredProducts = products.filter((p) => (p.name || "").toLowerCase().includes(q));
    activeIdx = 0;
    renderProductList();
  });

  document.addEventListener("keydown", (e) => {
    if (viewList.classList.contains("hidden") || filteredProducts.length === 0) return;
    if (e.key === "ArrowDown") {
      e.preventDefault();
      activeIdx = (activeIdx + 1) % filteredProducts.length;
      updateListSelection();
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      activeIdx = (activeIdx - 1 + filteredProducts.length) % filteredProducts.length;
      updateListSelection();
    } else if (e.key === "Enter") {
      e.preventDefault();
      openProductDetail(filteredProducts[activeIdx]);
    }
  });

  document.getElementById("btn-back-list").addEventListener("click", () => {
    showView(viewList);
    searchInput.focus();
  });

  // Đổi nội dung — xoay vòng variants tại chỗ, không gọi server
  document.getElementById("btn-reroll-text").addEventListener("click", () => {
    if (!draft || !draft.variants.length) return;
    variantIdx = (variantIdx + 1) % draft.variants.length;
    editableTextEl.value = draft.variants[variantIdx];
    // Nội dung dựng tại popup thì biết chính xác bản này từ mẫu nào
    if (variantTemplateIds && variantTemplateIds[variantIdx] != null) {
      draft.templateId = variantTemplateIds[variantIdx];
    }
  });

  // Bốc lại ảnh — lấy từ đầu pool, giữ đúng thứ tự ưu tiên của backend
  document.getElementById("btn-reroll-photos").addEventListener("click", () => {
    if (!draft) return;
    const target = imageTarget();
    const all = [...draft.selected, ...draft.pool];
    // pool đã được backend sắp ít dùng nhất lên đầu; đưa ảnh vừa dùng xuống cuối
    const rotated = [...draft.pool, ...draft.selected];
    draft.selected = rotated.slice(0, Math.min(target, all.length));
    draft.pool = rotated.slice(Math.min(target, all.length));
    renderDetailPhotos();
  });

  // ---------- Điền bài ----------

  function buildPayload() {
    return {
      productId: currentProduct.id,
      templateId: draft ? draft.templateId : null,
      content: editableTextEl.value,
      images: (draft ? draft.selected : []).map((img) => ({
        id: img.id,
        rawUrl: absUrl(img.rawUrl || img.url),
        fileName: img.fileName || img.filename || `anh_${img.id}.jpg`
      })),
      assetIds: (draft ? draft.selected : []).map((img) => img.id)
    };
  }

  document.getElementById("btn-fill-post").addEventListener("click", () => {
    if (!currentProduct) return;

    const btn = document.getElementById("btn-fill-post");
    btn.disabled = true;
    btn.textContent = "Đang điền lên Facebook...";

    const payload = buildPayload();
    const total = payload.images.length;

    uploadProgressText.textContent = total ? `0 / ${total} ảnh đã tải` : "Không có ảnh";
    filledHintText.textContent = "Đang xử lý...";

    chrome.runtime.sendMessage({ type: "MANUAL_FILL_REQUEST", payload }, async (res) => {
      btn.disabled = false;
      btn.textContent = "Điền vào bài đăng";

      if (!res || !res.ok) {
        try { await navigator.clipboard.writeText(payload.content); } catch (_) {}
        document.getElementById("error-reason-text").textContent =
          (res && res.error) || "Không tìm thấy khung tạo bài viết trên Facebook.";
        showView(viewError);
        return;
      }

      // Báo đúng sự thật về ảnh — không bao giờ nói đủ khi chưa chắc
      if (total === 0) {
        uploadProgressText.textContent = "Bài này không có ảnh.";
        filledHintText.textContent = "Kiểm tra nội dung rồi bấm Đăng.";
      } else if (!res.uploadCounted) {
        uploadProgressText.textContent = `Đã nạp ${res.attached} / ${total} ảnh.`;
        filledHintText.textContent = "Không đếm được ảnh đã tải — hãy xem bằng mắt rồi bấm Đăng.";
      } else if (res.uploadComplete) {
        uploadProgressText.textContent = `✓ ${res.uploadLoaded} / ${total} ảnh đã tải.`;
        filledHintText.textContent = "Bấm Đăng được rồi.";
      } else {
        uploadProgressText.textContent = `${res.uploadLoaded} / ${total} ảnh đã tải.`;
        filledHintText.textContent = "Chưa đủ ảnh. Chờ thêm rồi hãy bấm Đăng.";
      }

      if (res.skipped && res.skipped.length) {
        filledHintText.textContent += ` Bỏ qua ${res.skipped.length} ảnh lỗi.`;
      }
      if (res.textOk === false) {
        filledHintText.textContent += " Chữ có thể chưa vào — kiểm tra lại.";
      }
      if (res.leftoverImages > 0) {
        filledHintText.textContent += ` Còn ${res.leftoverImages} ảnh cũ chưa gỡ được — hãy xoá tay trước khi Đăng.`;
      }

      showView(viewFilled);
    });
  });

  // Tiến độ tải ảnh gửi về từ content script
  chrome.runtime.onMessage.addListener((msg) => {
    if (msg.type === "UPLOAD_PROGRESS" && !viewFilled.classList.contains("hidden")) {
      uploadProgressText.textContent = `${msg.loaded} / ${msg.total} ảnh đã tải`;
    }
  });

  // Đường lùi: chỉ copy chữ để dán tay vào Facebook
  document.getElementById("btn-copy-open").addEventListener("click", async () => {
    let ok = true;
    try { await navigator.clipboard.writeText(editableTextEl.value); } catch (_) { ok = false; }
    filledHintText.textContent = ok
      ? "Đã copy chữ — dán vào khung đăng Facebook."
      : "Không copy được — hãy bôi đen nội dung rồi Ctrl+C.";
    uploadProgressText.textContent = "Chế độ thủ công.";
    showView(viewFilled);
  });

  document.getElementById("btn-refill").addEventListener("click", () => showView(viewDetail));
  document.getElementById("btn-err-back").addEventListener("click", () => showView(viewDetail));
  document.getElementById("btn-open-fb-me").addEventListener("click", () => {
    chrome.tabs.create({ url: "https://www.facebook.com/me" });
  });

  // Trang quản lý kho do backend phục vụ ở thư mục gốc (static/index.html)
  document.getElementById("btn-open-admin").addEventListener("click", () => {
    chrome.tabs.create({ url: backendUrl + "/" });
  });

  // Init
  (async () => {
    await loadConfig();
    await Promise.all([fetchProducts(), fetchSettings()]);
  })();
})();
