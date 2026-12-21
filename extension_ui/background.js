importScripts("config.js", "group-runner.js");

// Service worker chỉ phục vụ luồng do NGƯỜI DÙNG bấm từ popup.
// Không có lịch, không polling, không tự mở Facebook khi bạn không ngồi máy.

// Cache selector trong phiên. Backend đổi selector thì chỉ cần tải lại extension.
let selectorCache = null;

/**
 * Nạp selector ghi đè từ backend. Đây là thứ cho phép sửa selector khi Facebook
 * đổi DOM mà không phải build lại extension — nên nó BẮT BUỘC phải được gắn
 * vào payload, nếu không content.js sẽ luôn dùng bộ mặc định.
 */
async function fetchSelectors(backendUrl) {
  if (selectorCache !== null) {
    return selectorCache;
  }
  try {
    const res = await fetch(`${backendUrl}${ENV.ENDPOINTS.SELECTORS}`, {
      headers: { "Accept": "application/json" }
    });
    selectorCache = res.ok ? await res.json() : {};
  } catch (e) {
    selectorCache = {};
  }
  return selectorCache;
}

async function getRuntimeConfig() {
  // Chỉ dùng BACKEND_URL trong config.js — không đọc giá trị lưu từ popup nữa.
  return {
    backendUrl: ENV.BACKEND_URL.replace(/\/$/, "")
  };
}

function waitForTabComplete(tabId) {
  return new Promise((resolve) => {
    const listener = (updatedTabId, info) => {
      if (updatedTabId === tabId && info.status === "complete") {
        chrome.tabs.onUpdated.removeListener(listener);
        resolve();
      }
    };
    chrome.tabs.onUpdated.addListener(listener);
    setTimeout(() => {
      chrome.tabs.onUpdated.removeListener(listener);
      resolve();
    }, 12000);
  });
}

function sendToTab(tabId, message) {
  return new Promise((resolve) => {
    chrome.tabs.sendMessage(tabId, message, (response) => {
      if (chrome.runtime.lastError) {
        resolve({ __noReceiver: true, error: chrome.runtime.lastError.message });
        return;
      }
      resolve(response || { ok: false, error: "Không có phản hồi từ trang Facebook" });
    });
  });
}

// Tìm tab Facebook đang mở. Nếu chưa có thì mở — hợp lệ vì người dùng vừa bấm nút.
async function resolveFacebookTab() {
  // 1. Tab đang xem trong cửa sổ đang dùng — nếu là Facebook thì điền luôn tại đó,
  //    không đổi tab, không tải lại trang (giữ nguyên khung đăng đang mở).
  const [current] = await chrome.tabs.query({ active: true, lastFocusedWindow: true });
  if (current && /^https:\/\/([a-z0-9-]+\.)*facebook\.com\//i.test(current.url || "")) {
    return current;
  }

  // 2. Tab Facebook khác đang mở: ưu tiên tab đang hiện trong cửa sổ của nó
  const tabs = await chrome.tabs.query({ url: ["https://*.facebook.com/*"] });
  const existing = tabs.find((t) => t.active) || tabs[0];
  if (existing) {
    await chrome.tabs.update(existing.id, { active: true });
    return existing;
  }

  const created = await chrome.tabs.create({ url: "https://www.facebook.com/me", active: true });
  await waitForTabComplete(created.id);
  // Chờ React/Lexical của Facebook hydrate xong
  await new Promise((r) => setTimeout(r, 1500));
  return created;
}

async function dispatchFill(payload) {
  const { backendUrl } = await getRuntimeConfig();

  // Gắn selector ghi đè vào payload — content.js đọc payload.selectors
  const withSelectors = { ...payload, selectors: await fetchSelectors(backendUrl) };

  const tab = await resolveFacebookTab();

  let result = await sendToTab(tab.id, { type: "FILL_FACEBOOK_POST", payload: withSelectors });

  // Tab mở trước khi cài extension thì chưa có content script — inject rồi thử lại
  if (result.__noReceiver) {
    try {
      await chrome.scripting.executeScript({
        target: { tabId: tab.id },
        files: ["config.js", "content.js"]
      });
      result = await sendToTab(tab.id, { type: "FILL_FACEBOOK_POST", payload: withSelectors });
    } catch (e) {
      return { ok: false, error: e.message || "Không inject được content script" };
    }
  }

  if (result.__noReceiver) {
    return { ok: false, error: "Không kết nối được với tab Facebook. Hãy tải lại trang." };
  }

  return result;
}

// Gọi confirm ở background, không ở popup — để popup đóng rồi vẫn ghi nhận được.
async function confirmDraft(payload, result) {
  if (!payload.productId || !Array.isArray(payload.assetIds)) return;

  const { backendUrl } = await getRuntimeConfig();
  const body = {
    productId: payload.productId,
    templateId: payload.templateId ?? null,
    assetIds: payload.assetIds,
    text: payload.content || "",
    result: result
  };

  try {
    await fetch(`${backendUrl}${ENV.ENDPOINTS.CONFIRM}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body)
    });
  } catch (e) {
    console.warn("[KhoHangFB] Không gọi được confirm:", e.message);
  }
}

// Tải byte ảnh cho content.js. Chạy ở đây để request mang origin của extension
// (backend chỉ cho phép origin này) và không bị chặn mixed content trên Facebook.
async function fetchImageAsBase64(url) {
  const { backendUrl } = await getRuntimeConfig();
  // Chỉ tải ảnh từ chính backend của mình
  if (!url.startsWith(backendUrl + "/")) {
    return { ok: false, error: "Địa chỉ ảnh không thuộc backend" };
  }
  try {
    const res = await fetch(url);
    if (!res.ok) return { ok: false, error: `Tải ảnh lỗi HTTP ${res.status}` };
    const buf = new Uint8Array(await res.arrayBuffer());
    let bin = "";
    for (let i = 0; i < buf.length; i += 0x8000) {
      bin += String.fromCharCode.apply(null, buf.subarray(i, i + 0x8000));
    }
    return { ok: true, mime: res.headers.get("Content-Type") || "image/jpeg", base64: btoa(bin) };
  } catch (e) {
    return { ok: false, error: e.message || "Không tải được ảnh" };
  }
}

chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  if (msg.type === "FETCH_IMAGE") {
    fetchImageAsBase64(msg.url).then(sendResponse);
    return true;
  }

  if (msg.type === "MANUAL_FILL_REQUEST") {
    (async () => {
      const res = await dispatchFill(msg.payload);

      // Chỉ đánh dấu đã dùng khi điền được thật.
      // FILLED = ảnh vào đủ. PARTIAL = điền xong nhưng ảnh chưa chắc đủ.
      if (res && res.ok) {
        await confirmDraft(msg.payload, res.uploadComplete ? "FILLED" : "PARTIAL");
      }

      sendResponse(res);
    })();
    return true;
  }

  if (msg.type === "FALLBACK_COPY_USED") {
    (async () => {
      await confirmDraft(msg.payload, "FALLBACK_COPY");
      sendResponse({ ok: true });
    })();
    return true;
  }
});
