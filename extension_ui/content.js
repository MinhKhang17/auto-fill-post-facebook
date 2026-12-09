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
      "tạo bài viết", "create post", "bạn đang nghĩ gì", "what's on your mind"
    ],
    // Ô soạn có nhãn chứa các cụm này thì KHÔNG BAO GIỜ được điền
    excludeTextboxText: [
      "bình luận", "comment", "trả lời", "reply", "viết câu trả lời",
      "tin nhắn", "message", "mô tả", "description", "chú thích", "caption"
    ],
    photoButtonText: [
      "ảnh/video", "photo/video", "thêm ảnh", "add photos"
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

    const res = await fetch(src);
    if (!res.ok) throw new Error(`Tải ảnh lỗi HTTP ${res.status}`);
    const blob = await res.blob();
    return new File([blob], filename, { type: blob.type || "image/jpeg" });
  }

  // ---------- Khung đăng bài ----------

  function lc(s) { return (s || "").toLowerCase(); }
  function hasAny(text, phrases) { const t = lc(text); return (phrases || []).some((p) => t.includes(p)); }

  function textboxLabel(tb) {
    return [
      tb.getAttribute("aria-label"),
      tb.getAttribute("aria-placeholder"),
      tb.getAttribute("data-placeholder"),
      // placeholder của Lexical là một phần tử anh em, không phải thuộc tính
      tb.parentElement && tb.parentElement.innerText && tb.parentElement.innerText.length < 120
        ? tb.parentElement.innerText : ""
    ].filter(Boolean).join(" ");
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
      if (hasAny(title, phrases) || labelled) return dlg;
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

    for (let i = 0; i < 25; i++) {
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
    for (let attempt = 0; attempt < 3; attempt++) {
      if (!textboxText(textbox)) return true;
      textbox.focus();
      await sleep(80);
      const range = document.createRange();
      range.selectNodeContents(textbox);
      const sel = window.getSelection();
      sel.removeAllRanges();
      sel.addRange(range);
      document.execCommand("delete", false, null);
      await sleep(120);
    }
    return !textboxText(textbox);
  }

  function findRemoveAttachmentButtons() {
    const scope = scopeEl();
    if (!scope) return [];
    const phrases = SEL.removeAttachmentText || DEFAULT_SELECTORS.removeAttachmentText;
    return Array.from(scope.querySelectorAll('[role="button"][aria-label], button[aria-label]'))
      .filter((b) => {
        const label = (b.getAttribute("aria-label") || "").toLowerCase();
        return phrases.some((p) => label.includes(p));
      });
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

  async function handleFillPost(payload) {
    try {
      applySelectorOverride(payload.selectors);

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

  chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
    if (msg.type === "FILL_FACEBOOK_POST") {
      handleFillPost(msg.payload).then(sendResponse);
      return true;
    }
    if (msg.type === "PING_CONTENT") {
      sendResponse({ ok: true });
      return false;
    }
  });
})();
