(() => {
  if (window.__khoHangFbInjected) return;
  window.__khoHangFbInjected = true;

  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

  // Selector mặc định. Backend có thể ghi đè qua GET /api/selectors
  // để sửa khi Facebook đổi DOM, không cần build lại extension.
  const DEFAULT_SELECTORS = {
    dialog:          '[role="dialog"]',
    textbox:         '[role="textbox"][contenteditable="true"]',
    fileInput:       'input[type="file"][accept*="image"]',
    uploadedPreview: 'img[src^="blob:"]',
    composerTriggerText: [
      "bạn đang nghĩ gì", "what's on your mind", "tạo bài viết", "create post"
    ],
    // Dấu hiệu nhận ra ĐÚNG khung "Tạo bài viết" (tiêu đề hộp thoại hoặc nhãn ô soạn)
    composerDialogText: [
      "tạo bài viết", "create post", "bạn đang nghĩ gì", "what's on your mind",
      "viết gì đó", "bạn viết gì đi", "write something", "tạo bài viết công khai",
      "create public post", "chỉnh sửa bài viết", "edit post"
    ],
    // Nút đăng của khung soạn — dấu hiệu thứ hai để nhận ra khung đang mở sẵn
    postButtonText: ["đăng", "post", "tiếp", "next"],
    // Ô soạn có nhãn chứa các cụm này thì KHÔNG BAO GIỜ được điền
    excludeTextboxText: [
      "bình luận", "comment", "trả lời", "reply", "viết câu trả lời",
      "tin nhắn", "message", "mô tả", "description", "chú thích", "caption"
    ],
    photoButtonText: [
      "ảnh/video", "photo/video", "thêm ảnh", "add photos", "add photo", "thêm ảnh hoặc video"
    ],
    // Nhãn (aria-label) của nút gỡ ảnh/video đã đính kèm trong khung đăng.
    // Chỉ dùng cụm từ cụ thể, KHÔNG dùng "xóa"/"đóng" trơn để tránh bấm nhầm nút đóng khung.
    removeAttachmentText: [
      "xóa ảnh", "xoá ảnh", "gỡ ảnh", "remove photo", "remove image",
      "xóa video", "xoá video", "gỡ video", "remove video",
      "xóa tất cả", "xoá tất cả", "gỡ tất cả", "remove all",
      "xóa nội dung đính kèm", "xoá nội dung đính kèm", "gỡ file đính kèm",
      "remove attachment", "remove post attachment"
    ]
  };

  let SEL = { ...DEFAULT_SELECTORS };

  function applySelectorOverride(override) {
    if (override && typeof override === "object") {
      SEL = { ...DEFAULT_SELECTORS, ...override };
    }
  }

  // ---------- Tiện ích ----------

  // Mọi thao tác (tìm ô nạp ảnh, đếm ảnh, gỡ ảnh) chỉ diễn ra TRONG khung tạo bài.
  // Không có khung thì trả về null — tuyệt đối không quét cả trang, vì trang
  // Facebook còn có ô bình luận, ô đổi ảnh bìa/ảnh đại diện...
  let composerDialog = null;
  function scopeEl() {
    if (composerDialog && document.contains(composerDialog)) return composerDialog;
    composerDialog = findComposerDialog();
    return composerDialog;
  }

  function matchesAnyText(el, phrases) {
    const txt = (el.getAttribute("aria-label") || el.innerText || "").toLowerCase();
    return phrases.some((p) => txt.includes(p));
  }

  // Chuyển URL ảnh (hoặc dataURL) thành đối tượng File để nạp vào input[type=file]
  async function toFileObject(imgItem, index) {
    const src = typeof imgItem === "string"
      ? imgItem
      : (imgItem.rawUrl || imgItem.url || imgItem.base64);

    const filename = (typeof imgItem === "object" && (imgItem.fileName || imgItem.filename))
      || `anh_${Date.now()}_${index + 1}.jpg`;

    if (!src) throw new Error("Ảnh không có rawUrl");

    if (src.startsWith("data:")) {
      const arr = src.split(",");
      const mimeMatch = arr[0].match(/:(.*?);/);
      const mime = mimeMatch ? mimeMatch[1] : "image/jpeg";
      const bstr = atob(arr[1]);
      let n = bstr.length;
      const u8arr = new Uint8Array(n);
      while (n--) u8arr[n] = bstr.charCodeAt(n);
      return new File([u8arr], filename, { type: mime });
    }

    // Tải ảnh qua background (service worker của extension), KHÔNG fetch thẳng từ
    // trang Facebook: backend chỉ nhận request từ origin chrome-extension://<id>,
    // và trang HTTPS của Facebook cũng không được gọi sang backend http://.
    const res = await new Promise((resolve) => {
      chrome.runtime.sendMessage({ type: "FETCH_IMAGE", url: src }, (r) => {
        if (chrome.runtime.lastError) resolve({ ok: false, error: chrome.runtime.lastError.message });
        else resolve(r || { ok: false, error: "Không có phản hồi" });
      });
    });
    if (!res.ok) throw new Error(res.error || "Tải ảnh lỗi");
    const bstr = atob(res.base64);
    const u8 = new Uint8Array(bstr.length);
    for (let i = 0; i < bstr.length; i++) u8[i] = bstr.charCodeAt(i);
    return new File([u8], filename, { type: res.mime || "image/jpeg" });
  }

  // ---------- Khung đăng bài ----------

  function lc(s) { return (s || "").toLowerCase(); }
  function hasAny(text, phrases) { const t = lc(text); return (phrases || []).some((p) => t.includes(p)); }

  function textboxLabel(tb) {
    // Placeholder của Lexical là phần tử anh em của ô soạn. Lấy chữ của khối cha
    // TRỪ phần nội dung đang có trong ô — nếu không, nội dung bài vừa điền (vd.
    // có chữ "bình luận") sẽ bị hiểu nhầm là nhãn ô bình luận.
    let sibling = "";
    const parent = tb.parentElement;
    if (parent) {
      const own = tb.innerText || "";
      const all = parent.innerText || "";
      const rest = own && all.includes(own) ? all.replace(own, "") : all;
      if (rest.length < 120) sibling = rest;
    }
    return [
      tb.getAttribute("aria-label"),
      tb.getAttribute("aria-placeholder"),
      tb.getAttribute("data-placeholder"),
      sibling
    ].filter(Boolean).join(" ");
  }

  // Khung có nút "Đăng"/"Post" (đúng chữ, không phải "Đăng nhập"...)
  function hasPostButton(dlg) {
    const words = SEL.postButtonText || DEFAULT_SELECTORS.postButtonText;
    return Array.from(dlg.querySelectorAll('[role="button"], button')).some((b) => {
      const t = lc((b.getAttribute("aria-label") || b.innerText || "").trim());
      return words.includes(t);
    });
  }

  function isExcludedTextbox(tb) {
    return hasAny(textboxLabel(tb), SEL.excludeTextboxText || DEFAULT_SELECTORS.excludeTextboxText);
  }

  function isVisible(el) {
    const r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0;
  }

  /**
   * Tìm khung "Tạo bài viết". Chỉ nhận hộp thoại:
   *  - đang hiện,
   *  - có ô soạn KHÔNG phải ô bình luận/trả lời/mô tả,
   *  - và (tiêu đề hộp thoại là "Tạo bài viết" HOẶC nhãn ô soạn là "Bạn đang nghĩ gì...").
   */
  function findComposerDialog() {
    const phrases = SEL.composerDialogText || DEFAULT_SELECTORS.composerDialogText;
    const dialogs = Array.from(document.querySelectorAll(SEL.dialog)).filter(isVisible);
    for (const dlg of dialogs) {
      const boxes = Array.from(dlg.querySelectorAll(SEL.textbox)).filter((tb) => isVisible(tb) && !isExcludedTextbox(tb));
      if (!boxes.length) continue;
      const heading = dlg.querySelector('h1, h2, [role="heading"]');
      const title = [dlg.getAttribute("aria-label"), heading && heading.innerText].filter(Boolean).join(" ");
      const labelled = boxes.some((tb) => hasAny(textboxLabel(tb), phrases));
      // Khung đang mở sẵn (cá nhân, nhóm, fanpage): có tiêu đề/nhãn quen, hoặc
      // có ô soạn + nút "Đăng" trong cùng hộp thoại.
      if (hasAny(title, phrases) || labelled || hasPostButton(dlg)) return dlg;
    }
    return findComposerPanel();
  }

  /**
   * Giao diện mới của Facebook: "Tạo bài viết" mở thành một khung chiếm nửa trái
   * màn hình (bên phải là "Bản xem trước"), KHÔNG còn là [role="dialog"].
   * Tìm ô soạn có nhãn "Bạn đang nghĩ gì?..." rồi đi ngược lên tới khối nhỏ nhất
   * chứa cả ô soạn lẫn nút "Đăng" — đó là khung tạo bài. Khối đó chỉ được có đúng
   * một ô soạn hợp lệ, để không bao giờ lan ra cả trang (ô bình luận...).
   */
  function findComposerPanel() {
    const phrases = SEL.composerDialogText || DEFAULT_SELECTORS.composerDialogText;
    const boxes = Array.from(document.querySelectorAll(SEL.textbox))
      .filter((tb) => isVisible(tb) && !isExcludedTextbox(tb) && hasAny(textboxLabel(tb), phrases));
    for (const tb of boxes) {
      let el = tb.parentElement;
      for (let depth = 0; el && el !== document.body && depth < 30; depth++, el = el.parentElement) {
        if (!hasPostButton(el)) continue;
        const valid = Array.from(el.querySelectorAll(SEL.textbox))
          .filter((x) => isVisible(x) && !isExcludedTextbox(x));
        if (valid.length === 1) return el;
        break;   // khối có nút Đăng nhưng chứa nhiều ô soạn: không chắc, bỏ qua
      }
    }
    return null;
  }

  function findComposerTextbox() {
    const dlg = scopeEl();
    if (!dlg) return null;
    return Array.from(dlg.querySelectorAll(SEL.textbox))
      .find((tb) => isVisible(tb) && !isExcludedTextbox(tb)) || null;
  }

  // Nút "Bạn đang nghĩ gì?" trên trang: phải là nút nhỏ, nằm NGOÀI mọi hộp thoại.
  function findComposerTrigger() {
    const phrases = SEL.composerTriggerText || DEFAULT_SELECTORS.composerTriggerText;
    return Array.from(document.querySelectorAll('[role="button"]')).find((el) => {
      if (el.closest(SEL.dialog) || !isVisible(el)) return false;
      const text = el.getAttribute("aria-label") || el.innerText || "";
      return text.length <= 80 && hasAny(text, phrases);
    }) || null;
  }

  async function openComposerModal() {
    composerDialog = null;
    if (findComposerTextbox()) return true;

    const trigger = findComposerTrigger();
    if (!trigger) return false;
    trigger.click();

    for (let i = 0; i < 40; i++) {
      await sleep(200);
      composerDialog = null;
      if (findComposerTextbox()) return true;
    }
    return false;
  }

  async function findOrRevealFileInput() {
    const scope = scopeEl();
    if (!scope) return null;
    let fileInput = scope.querySelector(SEL.fileInput);
    if (fileInput) return fileInput;

    // Facebook chỉ render input file sau khi bấm nút "Ảnh/video"
    const photoBtn = Array.from(scope.querySelectorAll('[role="button"]'))
      .find((b) => matchesAnyText(b, SEL.photoButtonText));

    if (photoBtn) {
      photoBtn.click();
      for (let i = 0; i < 15; i++) {
        await sleep(200);
        fileInput = scope.querySelector(SEL.fileInput);
        if (fileInput) return fileInput;
      }
    }
    return null;
  }

  // ---------- Dọn khung đăng trước khi điền (tránh trùng chữ/ảnh) ----------

  function textboxText(textbox) {
    return (textbox.innerText || "").replace(/\u200b/g, "").trim();
  }

  // Chọn đúng nội dung trong ô soạn (không phải cả trang) rồi xoá. Thử vài lần
  // vì editor Lexical của Facebook đôi khi chỉ xoá một đoạn mỗi lần.
  async function clearComposerText(textbox) {
    for (let attempt = 0; attempt < 4; attempt++) {
      if (!textboxText(textbox)) return true;
      textbox.focus();
      await sleep(80);
      if (attempt % 2 === 0) {
        const range = document.createRange();
        range.selectNodeContents(textbox);
        const sel = window.getSelection();
        sel.removeAllRanges();
        sel.addRange(range);
      } else {
        // Đang focus trong ô soạn nên selectAll chỉ chọn nội dung của ô
        document.execCommand("selectAll", false, null);
      }
      document.execCommand("delete", false, null);
      await sleep(120);
    }
    return !textboxText(textbox);
  }

  function findRemoveAttachmentButtons() {
    const scope = scopeEl();
    if (!scope) return [];
    const phrases = SEL.removeAttachmentText || DEFAULT_SELECTORS.removeAttachmentText;
    const byLabel = Array.from(scope.querySelectorAll('[role="button"][aria-label], button[aria-label]'))
      .filter((b) => {
        const label = (b.getAttribute("aria-label") || "").toLowerCase();
        return phrases.some((p) => label.includes(p));
      });
    if (byLabel.length) return byLabel;

    // Dự phòng: nút ngắn "Xóa"/"Gỡ"/"Remove" nằm cạnh ảnh xem trước (cùng khối
    // chứa ảnh nhưng KHÔNG chứa ô soạn chữ) — tránh bấm nhầm nút khác.
    const textbox = findComposerTextbox();
    const found = new Set();
    scope.querySelectorAll(SEL.uploadedPreview).forEach((img) => {
      let box = img.parentElement;
      for (let up = 0; box && box !== scope && up < 6; up++, box = box.parentElement) {
        if (textbox && box.contains(textbox)) break;
        const btn = Array.from(box.querySelectorAll('[role="button"][aria-label], button[aria-label]'))
          .find((b) => /^(xóa|xoá|gỡ|remove|delete)\b/i.test((b.getAttribute("aria-label") || "").trim())
            && (b.getAttribute("aria-label") || "").length <= 30);
        if (btn) { found.add(btn); break; }
      }
    });
    return Array.from(found);
  }

  // Gỡ ảnh/video còn sót từ lần điền trước. Trả về số ảnh còn lại (0 = sạch).
  async function clearComposerImages() {
    for (let round = 0; round < 15; round++) {
      if (countUploadedPreviews() === 0) return 0;
      const btns = findRemoveAttachmentButtons();
      if (!btns.length) break;
      btns[0].click();
      await sleep(250);
      // Facebook có thể hỏi xác nhận khi gỡ tất cả
      const confirmBtn = Array.from(document.querySelectorAll('[role="dialog"] [role="button"]'))
        .find((b) => /^(xóa|xoá|gỡ|remove|discard|bỏ)$/i.test((b.innerText || b.getAttribute("aria-label") || "").trim()));
      if (confirmBtn) { confirmBtn.click(); await sleep(250); }
    }
    return countUploadedPreviews();
  }

  async function insertPostText(textbox, text) {
    await clearComposerText(textbox);
    textbox.focus();
    await sleep(100);

    // Mô phỏng paste để giữ xuống dòng và emoji trong editor Lexical
    const dt = new DataTransfer();
    dt.setData("text/plain", text);
    textbox.dispatchEvent(new ClipboardEvent("paste", {
      bubbles: true,
      cancelable: true,
      clipboardData: dt
    }));

    await sleep(120);

    // Fallback nếu ClipboardEvent bị chặn
    if (!textbox.innerText || textbox.innerText.trim().length === 0) {
      document.execCommand("insertText", false, text);
      await sleep(80);
    }

    return Boolean(textbox.innerText && textbox.innerText.trim().length > 0);
  }

  // ---------- Đếm ảnh Facebook đã tải xong ----------

  function countUploadedPreviews() {
    try {
      const scope = scopeEl();
      return scope ? scope.querySelectorAll(SEL.uploadedPreview).length : 0;
    } catch (_) {
      return 0;
    }
  }

  function sendProgress(loaded, total, counted) {
    try {
      chrome.runtime.sendMessage({
        type: "UPLOAD_PROGRESS",
        loaded,
        total,
        counted
      });
    } catch (_) {
      // Popup đã đóng — bỏ qua
    }
  }

  // Chờ tới khi số preview bằng số ảnh đã nạp, hoặc hết thời gian.
  // Không bao giờ báo đủ khi chưa đếm được đủ.
  async function waitForUploads(expected, timeoutMs, baseline = 0) {
    const start = Date.now();
    let last = -1;

    while (Date.now() - start < timeoutMs) {
      const n = Math.max(0, countUploadedPreviews() - baseline);
      if (n !== last) {
        last = n;
        sendProgress(n, expected, true);
      }
      if (n >= expected) {
        return { loaded: n, complete: true, counted: true };
      }
      await sleep(300);
    }

    const n = Math.max(0, countUploadedPreviews() - baseline);
    // counted = false nghĩa là selector không khớp, không phải ảnh lỗi.
    return { loaded: n, complete: false, counted: n > 0 };
  }

  // ---------- Luồng chính ----------

  async function handleFillPost(payload, keepSelectors = false) {
    try {
      if (!keepSelectors) applySelectorOverride(payload.selectors);

      const opened = await openComposerModal();
      if (!opened) {
        return {
          ok: false,
          error: "Chưa thấy khung \"Tạo bài viết\". Hãy mở trang cá nhân (hoặc trang chủ) Facebook, bấm vào ô \"Bạn đang nghĩ gì?\" rồi bấm Điền lại."
        };
      }

      if (!findComposerTextbox()) {
        return { ok: false, error: "Không tìm thấy ô nhập nội dung trong khung Tạo bài viết." };
      }

      // 0. Dọn chữ và ảnh cũ trong khung đăng để không bị trùng khi điền lại
      const textCleared = await clearComposerText(findComposerTextbox());
      const leftoverImages = await clearComposerImages();
      if (leftoverImages > 0) {
        console.warn("[KhoHangFB] Còn", leftoverImages, "ảnh cũ không gỡ được");
      }

      const images = payload.images || [];
      let attached = 0;
      const skipped = [];

      // 1. Nạp ảnh — gom hết vào MỘT DataTransfer, gán MỘT lần
      if (images.length > 0) {
        const fileInput = await findOrRevealFileInput();
        if (!fileInput) {
          return { ok: false, error: "Không tìm thấy ô nạp ảnh của Facebook." };
        }

        const dt = new DataTransfer();
        for (let i = 0; i < images.length; i++) {
          try {
            dt.items.add(await toFileObject(images[i], i));
            attached++;
          } catch (err) {
            skipped.push(images[i] && (images[i].fileName || images[i].id) || `#${i + 1}`);
            console.warn("[KhoHangFB] Bỏ qua ảnh lỗi:", err);
          }
        }

        if (dt.files.length === 0) {
          return { ok: false, error: "Không tải được ảnh nào từ backend." };
        }

        fileInput.files = dt.files;
        fileInput.dispatchEvent(new Event("change", { bubbles: true }));

        // Chờ Facebook bắt đầu render preview, tối đa 2s — không chờ cứng
        for (let i = 0; i < 10; i++) {
          if (countUploadedPreviews() > 0) break;
          await sleep(200);
        }
      }

      // 2. Điền nội dung
      const textbox = findComposerTextbox();
      if (!textbox) {
        return { ok: false, error: "Mất ô nhập nội dung sau khi nạp ảnh." };
      }
      const textOk = await insertPostText(textbox, payload.content || "");

      // 3. Chờ ảnh tải xong và báo tiến độ thật
      let upload = { loaded: 0, complete: true, counted: true };
      if (attached > 0) {
        upload = await waitForUploads(
          attached,
          (typeof ENV !== "undefined" && ENV.UPLOAD_WAIT_TIMEOUT_MS) || 45000,
          leftoverImages
        );
      }

      return {
        ok: true,
        textOk,
        attached,
        skipped,
        totalImages: images.length,
        uploadLoaded: upload.loaded,
        textCleared,
        leftoverImages,
        uploadComplete: upload.complete,
        uploadCounted: upload.counted
      };
    } catch (e) {
      return { ok: false, error: e.message || "Lỗi khi thao tác trên DOM Facebook" };
    }
  }

  // ---------- Đăng vào nhóm ----------

  // Chuẩn hoá tên để so: bỏ dấu câu, emoji, khoảng trắng; giữ chữ có dấu và số.
  function normName(s) {
    return String(s || "").normalize("NFC").toLowerCase().replace(/[^\p{L}\p{N}]+/gu, "");
  }

  // Tiêu đề trang nhóm: các h1 đang hiện trong vùng chính của trang
  function groupHeadings() {
    const root = document.querySelector('[role="main"]') || document.body;
    return Array.from(root.querySelectorAll('h1, [role="heading"][aria-level="1"]'))
      .filter(isVisible)
      .map((h) => (h.innerText || "").trim())
      .filter(Boolean);
  }

  /**
   * Chỉ điền khi CHẮC CHẮN đang ở đúng nhóm:
   *  - địa chỉ trang là /groups/<...> (đúng mã nhóm, hoặc Facebook đổi sang tên rút gọn),
   *  - và tiêu đề trang nhóm trùng với tên nhóm lúc quét.
   * Sai một trong hai là dừng, báo lỗi rõ, không chạm vào trang.
   */
  async function verifyGroupPage(expected) {
    const key = String(expected.fbKey || "").toLowerCase();
    const want = normName(expected.fbName);
    const m = location.pathname.match(/^\/groups\/([^/]+)/);
    if (!m) {
      return { ok: false, error: `Facebook không mở trang nhóm mà chuyển sang ${location.pathname}. Có thể bạn chưa đăng nhập hoặc đã rời nhóm.` };
    }
    const urlKeyOk = m[1].toLowerCase() === key;

    let heads = [];
    for (let i = 0; i < 25; i++) {          // chờ tối đa ~10 giây cho tiêu đề hiện
      heads = groupHeadings();
      if (want && heads.some((h) => { const n = normName(h); return n && (n === want || n.includes(want) || want.includes(n)); })) {
        return { ok: true, urlKeyOk };
      }
      await sleep(400);
    }
    if (!want) {
      return { ok: false, error: "Nhóm này chưa có tên Facebook để đối chiếu. Hãy quét lại danh sách nhóm." };
    }
    return {
      ok: false,
      error: `Trang đang mở không phải nhóm "${expected.fbName}" (tiêu đề thấy: "${heads[0] || "không có"}"). ` +
        "Có thể bạn đã rời nhóm, nhóm đổi tên, hoặc Facebook đổi giao diện. Đã dừng, chưa điền gì."
    };
  }

  const GROUP_TRIGGER_TEXT = [
    "bạn viết gì đi", "viết gì đó", "write something", "tạo bài viết công khai",
    "create a public post", "bạn đang nghĩ gì", "what's on your mind", "tạo bài viết", "create post"
  ];

  // Sau khi điền, theo dõi khung đăng: bấm "Đăng" rồi khung đóng = đã đăng.
  let groupWatch = null;
  function watchGroupComposer(jobId, idx) {
    if (groupWatch) groupWatch.stop();
    const panel = scopeEl();
    if (!panel) return;
    const postWords = SEL.postButtonText || DEFAULT_SELECTORS.postButtonText;
    let clickedPost = false;

    const onClick = (e) => {
      const btn = e.target && e.target.closest && e.target.closest('[role="button"], button');
      if (!btn || !panel.contains(btn)) return;
      const t = lc((btn.getAttribute("aria-label") || btn.innerText || "").trim());
      if (postWords.includes(t) && t !== "tiếp" && t !== "next") clickedPost = true;
    };
    document.addEventListener("click", onClick, true);

    const timer = setInterval(() => {
      const gone = !document.contains(panel) || !isVisible(panel);
      if (!gone) return;
      stop();
      try {
        chrome.runtime.sendMessage({ type: "GROUP_COMPOSER_RESULT", jobId, idx, posted: clickedPost });
      } catch (_) { /* extension vừa tải lại */ }
    }, 1000);

    function stop() {
      clearInterval(timer);
      document.removeEventListener("click", onClick, true);
      groupWatch = null;
    }
    groupWatch = { stop };
  }

  async function handleFillGroupPost(payload) {
    try {
      applySelectorOverride(payload.selectors);
      const expected = payload.expectedGroup || {};

      const check = await verifyGroupPage(expected);
      if (!check.ok) return check;

      // Ở trang nhóm, ô mở khung đăng có chữ "Bạn viết gì đi..." thay vì "Bạn đang nghĩ gì"
      SEL = {
        ...SEL,
        composerTriggerText: Array.from(new Set([...(SEL.composerTriggerText || []), ...GROUP_TRIGGER_TEXT])),
        composerDialogText: Array.from(new Set([...(SEL.composerDialogText || []), ...GROUP_TRIGGER_TEXT]))
      };

      const res = await handleFillPost(payload, true);
      if (!res.ok) {
        return { ...res, error: `Nhóm "${expected.fbName}": ${res.error}` };
      }

      // Kiểm tra lần nữa: điền xong vẫn phải đang ở đúng nhóm
      const m = location.pathname.match(/^\/groups\/([^/]+)/);
      if (!m) {
        return { ok: false, error: "Trang đã rời khỏi nhóm trong lúc điền. Đừng bấm Đăng — hãy kiểm tra lại." };
      }

      watchGroupComposer(payload.jobId, payload.idx);
      return res;
    } catch (e) {
      return { ok: false, error: e.message || "Lỗi khi điền vào nhóm" };
    }
  }

  chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
    if (msg.type === "FILL_GROUP_POST") {
      handleFillGroupPost(msg.payload).then(sendResponse);
      return true;
    }
    if (msg.type === "FILL_FACEBOOK_POST") {
      handleFillPost(msg.payload).then(sendResponse);
      return true;
    }
    if (msg.type === "PING_CONTENT") {
      sendResponse({ ok: true });
      return false;
    }
  });

  // ---------- Bảng tiến độ đăng nhiều nhóm, hiện ngay trên trang Facebook ----------
  //
  // Popup của extension tự đóng khi tab Facebook hiện lên, nên tiến độ, đếm ngược
  // và các nút (Tôi đã đăng / Điền lại / Bỏ qua / Dừng) được vẽ ở góc dưới phải
  // của trang nhóm. Dùng shadow DOM để không đụng vào giao diện Facebook và để
  // các hàm tìm khung đăng ở trên không bao giờ nhìn thấy các nút này.

  const JOB_STATE_LABEL = {
    pending: "chờ", filling: "đang điền", awaitPost: "chờ bạn bấm Đăng",
    posted: "đã đăng", skipped: "bỏ qua", error: "lỗi"
  };
  let overlayHost = null, overlayTicker = null, overlayDismissedJob = null;

  // Chỉ hiện ở đúng tab mà lượt đăng đang dùng (background trả về id tab của trang này)
  let myTabId = null;

  function removeOverlay() {
    clearInterval(overlayTicker);
    if (overlayHost) overlayHost.remove();
    overlayHost = null;
  }

  function renderOverlay(job) {
    if (!job || overlayDismissedJob === job.id || myTabId == null || job.tabId !== myTabId) {
      removeOverlay();
      return;
    }
    if (!overlayHost || !document.contains(overlayHost)) {
      overlayHost = document.createElement("div");
      overlayHost.id = "khohang-job-panel";
      overlayHost.style.cssText = "position:fixed;right:16px;bottom:16px;z-index:2147483646";
      overlayHost.attachShadow({ mode: "open" });
      document.body.appendChild(overlayHost);
    }
    const root = overlayHost.shadowRoot;
    const finished = ["done", "stopped"].includes(job.status);
    const posted = job.items.filter((i) => i.state === "posted").length;
    const cur = job.items[Math.min(job.idx, job.items.length - 1)];
    const color = { awaitPost: "#d9f5b8", error: "#ffdad6", limit: "#ffdad6", waiting: "#fef3c7" }[job.status] || "#efeeeb";

    root.innerHTML = `
      <style>
        .box { font: 13px system-ui, sans-serif; width: 320px; background: #fff; color: #1b1c1a; border-radius: 12px;
               box-shadow: 0 8px 28px rgba(0,0,0,.28); overflow: hidden; }
        .head { display: flex; align-items: center; gap: 8px; padding: 10px 12px; background: #9b2f00; color: #fff; font-weight: 700; }
        .head span { flex: 1; }
        .head button { background: transparent; border: 0; color: #fff; cursor: pointer; font-size: 15px; }
        .msg { padding: 10px 12px; line-height: 1.4; font-weight: 600; }
        ol { margin: 0; padding: 4px 12px 4px 30px; max-height: 120px; overflow: auto; }
        li { margin: 2px 0; }
        li.cur { font-weight: 700; }
        .st { font-size: 11px; color: #59413a; }
        .acts { display: flex; flex-wrap: wrap; gap: 6px; padding: 10px 12px; border-top: 1px solid #eee; }
        .acts button { border: 1px solid #8d7168; background: #fff; border-radius: 6px; padding: 6px 10px; cursor: pointer; font: inherit; }
        .acts .main { background: #9b2f00; color: #fff; border-color: #9b2f00; font-weight: 700; flex-basis: 100%; }
        .acts .danger { color: #ba1a1a; border-color: #ba1a1a; }
        .note { font-size: 11px; color: #59413a; padding: 0 12px 10px; }
      </style>
      <div class="box">
        <div class="head"><span>Kho Hàng FB · ${posted}/${job.items.length} đã đăng</span>
          <button data-act="min" title="Ẩn bảng này">✕</button></div>
        <div class="msg" style="background:${color}"></div>
        <ol></ol>
        <div class="acts"></div>
        <div class="note">Extension không tự bấm Đăng.</div>
      </div>`;

    const msgEl = root.querySelector(".msg");
    const tick = () => {
      if (job.status === "waiting" && job.nextAt) {
        const left = Math.max(0, Math.round((job.nextAt - Date.now()) / 1000));
        msgEl.textContent = `Nghỉ cho an toàn: còn ${Math.floor(left / 60)}:${String(left % 60).padStart(2, "0")} ` +
          `rồi tự mở nhóm "${cur.name}".`;
      } else {
        msgEl.textContent = job.message || "";
      }
    };
    clearInterval(overlayTicker);
    tick();
    if (job.status === "waiting") overlayTicker = setInterval(tick, 1000);

    const ol = root.querySelector("ol");
    job.items.forEach((it, i) => {
      const li = document.createElement("li");
      if (i === job.idx && !finished) li.className = "cur";
      li.textContent = it.name + " ";
      const st = document.createElement("span");
      st.className = "st";
      st.textContent = "· " + (JOB_STATE_LABEL[it.state] || it.state);
      li.appendChild(st);
      ol.appendChild(li);
    });

    const acts = root.querySelector(".acts");
    const addBtn = (label, type, cls = "") => {
      const b = document.createElement("button");
      b.textContent = label;
      if (cls) b.className = cls;
      b.addEventListener("click", () => {
        if (type === "GROUP_JOB_STOP" && !window.confirm("Dừng lượt đăng? Các nhóm chưa điền sẽ bị bỏ qua.")) return;
        try { chrome.runtime.sendMessage({ type }); } catch (_) { /* extension vừa tải lại */ }
      });
      acts.appendChild(b);
    };
    if (job.status === "awaitPost") addBtn("Tôi đã bấm Đăng xong", "GROUP_JOB_POSTED", "main");
    if (["error", "awaitPost", "limit"].includes(job.status)) addBtn("Điền lại nhóm này", "GROUP_JOB_RETRY");
    if (!finished) addBtn("Bỏ qua nhóm này", "GROUP_JOB_SKIP");
    if (!finished) addBtn("Dừng", "GROUP_JOB_STOP", "danger");
    if (finished) addBtn("Đóng", "GROUP_JOB_CLEAR", "main");

    root.querySelector('[data-act="min"]').addEventListener("click", () => {
      overlayDismissedJob = job.id;
      removeOverlay();
    });
  }

  try {
    chrome.runtime.sendMessage({ type: "GET_MY_TAB_ID" }, (r) => {
      if (chrome.runtime.lastError || !r) return;
      myTabId = r.tabId;
      chrome.storage.local.get("groupJob").then((o) => renderOverlay(o.groupJob));
    });
    chrome.storage.onChanged.addListener((changes, area) => {
      if (area === "local" && changes.groupJob) renderOverlay(changes.groupJob.newValue);
    });
  } catch (_) { /* storage không dùng được ở trang này */ }
})();
