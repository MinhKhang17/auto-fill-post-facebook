// Đăng nhiều nhóm — chạy trong service worker (background.js nạp file này).
//
// Hai việc:
//  1. Quét danh sách nhóm đã tham gia ở facebook.com/groups/joins rồi gửi về backend.
//  2. Chạy "lượt đăng nhiều nhóm" sau khi người dùng đã xem trước và bấm Xác nhận:
//     mở từng nhóm -> kiểm tra đúng nhóm -> điền -> CHỜ NGƯỜI DÙNG TỰ BẤM ĐĂNG
//     -> nghỉ ngẫu nhiên (cài ở backend) -> nhóm tiếp theo.
//
// Trạng thái lưu trong chrome.storage.local (khoá "groupJob") nên đóng popup hay
// service worker bị tắt giữa chừng đều không mất. Khoảng nghỉ dùng chrome.alarms.
// Extension KHÔNG BAO GIỜ tự bấm Đăng.

const GROUP_JOB_KEY = "groupJob";
const GROUP_SCRAPE_KEY = "groupScrape";
const GROUP_ALARM = "groupJobNext";

function gSleep(ms) {
  return new Promise((r) => setTimeout(r, ms));
}

async function gBackend() {
  return ENV.BACKEND_URL.replace(/\/$/, "");
}

async function gApi(path, options = {}) {
  const base = await gBackend();
  const res = await fetch(base + path, {
    ...options,
    headers: { "Accept": "application/json", ...(options.body ? { "Content-Type": "application/json" } : {}) }
  });
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch (_) { data = null; }
  if (!res.ok) {
    throw new Error((data && data.message) || `Backend lỗi HTTP ${res.status}`);
  }
  return data;
}

// Mở/đổi trang trong tab rồi chờ tải xong. Gắn listener TRƯỚC khi đổi URL để không lỡ sự kiện.
function navigateAndWait(tabId, url, timeoutMs = 25000) {
  return new Promise((resolve) => {
    let done = false;
    const finish = (ok) => {
      if (done) return;
      done = true;
      chrome.tabs.onUpdated.removeListener(listener);
      resolve(ok);
    };
    const listener = (id, info) => {
      if (id === tabId && info.status === "complete") finish(true);
    };
    chrome.tabs.onUpdated.addListener(listener);
    chrome.tabs.update(tabId, { url, active: true }).catch(() => finish(false));
    setTimeout(() => finish(true), timeoutMs);
  });
}

async function tabAlive(tabId) {
  if (!tabId) return false;
  try { await chrome.tabs.get(tabId); return true; } catch (_) { return false; }
}

async function sendWithInject(tabId, message) {
  let res = await sendToTab(tabId, message);
  if (res.__noReceiver) {
    try {
      await chrome.scripting.executeScript({ target: { tabId }, files: ["config.js", "content.js"] });
    } catch (e) {
      const m = e.message || "";
      return {
        ok: false,
        error: /error page/i.test(m)
          ? "Không tải được trang nhóm (mất mạng hoặc Facebook lỗi). Chưa điền gì."
          : (m || "Không inject được content script")
      };
    }
    res = await sendToTab(tabId, message);
  }
  if (res.__noReceiver) {
    return { ok: false, error: "Không kết nối được với tab Facebook. Hãy tải lại trang." };
  }
  return res;
}

// ======================= 1. Quét nhóm đã tham gia =======================

// Hàm này chạy TRONG trang facebook.com/groups/joins (qua scripting.executeScript),
// nên phải tự chứa đủ mọi thứ nó cần.
async function scrapeJoinedGroupsInPage() {
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const RESERVED = new Set(["joins", "feed", "discover", "create", "notifications", "search",
    "category", "your_groups", "membership", "browse", "you", "requests"]);
  const SKIP_NAMES = /^(xem nhóm|view group|truy cập nhóm|visit group|tham gia|join|đã tham gia|joined)$/i;

  if (!/^\/groups\/joins/.test(location.pathname)) {
    return { ok: false, error: "Facebook không mở được trang nhóm đã tham gia (có thể chưa đăng nhập)." };
  }

  const banner = document.createElement("div");
  banner.textContent = "Kho Hàng FB đang quét danh sách nhóm bạn đã tham gia… Đừng đóng tab này.";
  banner.style.cssText = "position:fixed;top:0;left:0;right:0;z-index:2147483647;background:#1877f2;color:#fff;" +
    "font:600 14px system-ui;padding:10px;text-align:center";
  document.body.appendChild(banner);

  const found = new Map();
  const collect = () => {
    const root = document.querySelector('[role="main"]') || document.body;
    root.querySelectorAll('a[href*="/groups/"]').forEach((a) => {
      let u;
      try { u = new URL(a.getAttribute("href"), location.href); } catch (_) { return; }
      if (!/(^|\.)facebook\.com$/i.test(u.hostname)) return;
      const m = u.pathname.match(/^\/groups\/([A-Za-z0-9._-]+)\/?$/);
      if (!m || RESERVED.has(m[1].toLowerCase())) return;
      const key = m[1];
      let name = (a.innerText || "").split("\n").map((s) => s.trim()).find(Boolean) || "";
      if (SKIP_NAMES.test(name)) name = "";
      if (!found.has(key) || (!found.get(key) && name)) found.set(key, name);
    });
  };

  try {
    await sleep(1500);
    let stable = 0, lastCount = -1, lastHeight = -1;
    for (let round = 0; round < 120 && stable < 4; round++) {
      collect();
      banner.textContent = `Kho Hàng FB đang quét nhóm… đã thấy ${found.size} nhóm. Đừng đóng tab này.`;
      try {
        chrome.storage.local.set({ groupScrape: { state: "running", at: Date.now(), message: `Đang quét… đã thấy ${found.size} nhóm.` } });
      } catch (_) { /* không sao */ }
      window.scrollTo(0, document.documentElement.scrollHeight);
      await sleep(1400);
      const h = document.documentElement.scrollHeight;
      if (found.size === lastCount && h === lastHeight) stable++;
      else stable = 0;
      lastCount = found.size;
      lastHeight = h;
    }
    collect();
  } finally {
    banner.remove();
  }

  return { ok: true, groups: Array.from(found, ([fbKey, name]) => ({ fbKey, name })) };
}

// Popup tự đóng khi tab Facebook hiện lên, nên kết quả quét được báo NGAY TRÊN TRANG.
async function showScrapeResultInPage(tabId, ok, message) {
  const adminUrl = (await gBackend()) + "/#groups";
  try {
    await chrome.scripting.executeScript({
      target: { tabId },
      args: [ok, message, adminUrl],
      func: (ok, message, adminUrl) => {
        const old = document.getElementById("khohang-scrape-result");
        if (old) old.remove();
        const host = document.createElement("div");
        host.id = "khohang-scrape-result";
        host.style.cssText = "position:fixed;top:12px;left:50%;transform:translateX(-50%);z-index:2147483647";
        const root = host.attachShadow({ mode: "open" });
        const box = document.createElement("div");
        box.style.cssText = `font:14px system-ui;background:${ok ? "#e7f6dd" : "#ffdad6"};color:#1b1c1a;` +
          "border-radius:10px;box-shadow:0 6px 24px rgba(0,0,0,.25);padding:14px 16px;max-width:520px;display:flex;gap:12px;align-items:center";
        const text = document.createElement("div");
        text.style.flex = "1";
        text.textContent = (ok ? "✓ " : "✕ ") + message;
        box.appendChild(text);
        if (ok) {
          const a = document.createElement("a");
          a.href = adminUrl;
          a.target = "_blank";
          a.textContent = "Bật nhóm";
          a.style.cssText = "background:#9b2f00;color:#fff;padding:6px 10px;border-radius:6px;text-decoration:none;font-weight:600;white-space:nowrap";
          box.appendChild(a);
        }
        const x = document.createElement("button");
        x.textContent = "Đóng";
        x.style.cssText = "border:1px solid #8d7168;background:#fff;border-radius:6px;padding:5px 9px;cursor:pointer";
        x.addEventListener("click", () => host.remove());
        box.appendChild(x);
        root.appendChild(box);
        document.body.appendChild(host);
      }
    });
  } catch (_) { /* tab đã đóng */ }
}

async function scrapeGroups() {
  const setStatus = (s) => chrome.storage.local.set({ [GROUP_SCRAPE_KEY]: { ...s, at: Date.now() } });
  await setStatus({ state: "running", message: "Đang quét danh sách nhóm..." });

  let tab;
  try {
    tab = await chrome.tabs.create({ url: "about:blank", active: true });
    await navigateAndWait(tab.id, ENV.GROUPS_JOINED_URL);
    await gSleep(2500);
    const [inj] = await chrome.scripting.executeScript({ target: { tabId: tab.id }, func: scrapeJoinedGroupsInPage });
    const res = inj && inj.result;
    if (!res || !res.ok) throw new Error((res && res.error) || "Không đọc được trang nhóm.");
    if (!res.groups.length) throw new Error("Không thấy nhóm nào. Facebook có thể đã đổi giao diện trang nhóm.");

    const r = await gApi(ENV.ENDPOINTS.GROUPS_IMPORT, {
      method: "POST",
      body: JSON.stringify({ groups: res.groups })
    });
    const result = {
      state: "done",
      found: res.groups.length,
      added: r.added,
      total: r.total,
      message: `Quét xong: thấy ${res.groups.length} nhóm, thêm mới ${r.added}. Nhóm mới đang TẮT — hãy bật nhóm muốn đăng.`
    };
    await setStatus(result);
    await showScrapeResultInPage(tab.id, true, result.message);
    return { ok: true, ...result };
  } catch (e) {
    await setStatus({ state: "error", message: e.message || "Quét nhóm lỗi" });
    if (tab) await showScrapeResultInPage(tab.id, false, e.message || "Quét nhóm lỗi");
    return { ok: false, error: e.message || "Quét nhóm lỗi" };
  }
}

// ======================= 2. Lượt đăng nhiều nhóm =======================

async function loadJob() {
  const o = await chrome.storage.local.get(GROUP_JOB_KEY);
  return o[GROUP_JOB_KEY] || null;
}

async function saveJob(job) {
  await chrome.storage.local.set({ [GROUP_JOB_KEY]: job });
}

function randomDelayMs(minSec, maxSec) {
  const lo = Math.max(30, Number(minSec) || 120);
  const hi = Math.max(lo, Number(maxSec) || 300);
  return Math.round((lo + Math.random() * (hi - lo)) * 1000);
}

async function startGroupJob(input) {
  const existing = await loadJob();
  if (existing && !["done", "stopped"].includes(existing.status)) {
    return { ok: false, error: "Đang có một lượt đăng nhóm chưa xong. Hãy dừng nó trước." };
  }
  if (!input || !Array.isArray(input.items) || !input.items.length) {
    return { ok: false, error: "Chưa chọn nhóm nào." };
  }
  const quota = await gApi(ENV.ENDPOINTS.GROUPS_QUOTA);
  if (input.items.length > quota.remaining) {
    return { ok: false, error: `Hôm nay chỉ còn được đăng ${quota.remaining} nhóm (giới hạn ${quota.dailyLimit}/ngày).` };
  }

  const job = {
    id: Date.now(),
    productId: input.productId,
    productName: input.productName || "",
    createdAt: Date.now(),
    status: "running",
    message: "Đang mở nhóm đầu tiên...",
    idx: 0,
    tabId: null,
    nextAt: null,
    items: input.items.map((it) => ({ ...it, state: "pending", error: null }))
  };
  await saveJob(job);
  runCurrentItem();   // không await: popup có thể đóng ngay khi tab Facebook hiện lên
  return { ok: true };
}

let groupRunLock = false;

async function runCurrentItem() {
  if (groupRunLock) return;
  groupRunLock = true;
  try {
    let job = await loadJob();
    if (!job || ["done", "stopped", "error", "awaitPost", "limit"].includes(job.status)) return;

    if (job.idx >= job.items.length) {
      job.status = "done";
      job.message = "Đã chạy hết các nhóm.";
      await saveJob(job);
      return;
    }

    const item = job.items[job.idx];

    // Kiểm tra giới hạn mỗi ngày TRƯỚC mỗi nhóm
    let quota;
    try {
      quota = await gApi(ENV.ENDPOINTS.GROUPS_QUOTA);
    } catch (e) {
      return failCurrent(job, "Không gọi được backend để kiểm tra giới hạn: " + e.message);
    }
    if (quota.remaining <= 0) {
      job.status = "limit";
      job.message = `Đã đạt giới hạn ${quota.dailyLimit} bài nhóm hôm nay. Các nhóm còn lại chưa điền.`;
      await saveJob(job);
      return;
    }

    job.status = "running";
    item.state = "filling";
    item.error = null;
    job.message = `Đang mở nhóm "${item.name}"...`;
    await saveJob(job);

    // Một tab riêng cho cả lượt đăng, dùng lại giữa các nhóm
    if (!(await tabAlive(job.tabId))) {
      const tab = await chrome.tabs.create({ url: "about:blank", active: true });
      job.tabId = tab.id;
      await saveJob(job);
    }
    await navigateAndWait(job.tabId, item.url);
    await gSleep(2500);   // chờ React của Facebook dựng xong trang nhóm

    const selectors = await fetchSelectors(await gBackend());
    const res = await sendWithInject(job.tabId, {
      type: "FILL_GROUP_POST",
      payload: {
        content: item.content,
        images: item.images,
        selectors,
        expectedGroup: { fbKey: item.fbKey, fbName: item.fbName || item.name },
        jobId: job.id,
        idx: job.idx
      }
    });

    const myIdx = job.idx, myId = job.id;
    job = await loadJob();
    // Trong lúc điền, người dùng có thể đã bấm Dừng/Bỏ qua: khi đó bỏ kết quả này
    if (!job || job.id !== myId || job.idx !== myIdx || job.status !== "running") return;
    const cur = job.items[job.idx];
    if (!res || !res.ok) {
      return failCurrent(job, (res && res.error) || "Không điền được vào nhóm này.");
    }

    cur.state = "awaitPost";
    cur.fill = {
      uploadComplete: !!res.uploadComplete,
      uploadLoaded: res.uploadLoaded || 0,
      attached: res.attached || 0,
      textOk: res.textOk !== false
    };
    job.status = "awaitPost";
    job.message = res.uploadComplete || !cur.images.length
      ? `Đã điền vào "${cur.name}". Kiểm tra lại rồi TỰ BẤM ĐĂNG.`
      : `Đã điền vào "${cur.name}" nhưng ảnh chưa tải đủ (${res.uploadLoaded}/${res.attached}). Chờ đủ ảnh rồi bấm Đăng.`;
    await saveJob(job);
  } catch (e) {
    const job = await loadJob();
    if (job) await failCurrent(job, e.message || "Lỗi không rõ");
  } finally {
    groupRunLock = false;
  }
  // Người dùng bấm Bỏ qua trong lúc đang điền: nhóm kế tiếp đang chờ chạy
  const after = await loadJob();
  if (after && after.status === "running" && after.items[after.idx] && after.items[after.idx].state === "pending") {
    runCurrentItem();
  }
}

async function failCurrent(job, message) {
  const item = job.items[job.idx];
  if (item) {
    item.state = "error";
    item.error = message;
  }
  job.status = "error";
  job.message = message;
  await saveJob(job);
}

// Người dùng đã bấm Đăng (content.js thấy khung đóng sau khi bấm, hoặc người dùng bấm "Tôi đã đăng").
async function markCurrentPosted(source) {
  const job = await loadJob();
  if (!job || job.status !== "awaitPost") return { ok: false, error: "Không có nhóm nào đang chờ đăng." };
  const item = job.items[job.idx];
  item.state = "posted";
  item.postedAt = Date.now();
  item.postedBy = source;

  try {
    await gApi(`${ENV.ENDPOINTS.GROUPS}/${encodeURIComponent(item.groupId)}/posted`, {
      method: "POST",
      body: JSON.stringify({ productId: job.productId })
    });
  } catch (e) {
    console.warn("[KhoHangFB] Không ghi được lượt đăng nhóm:", e.message);
  }
  await confirmDraft({
    productId: job.productId,
    templateId: item.templateId ?? null,
    assetIds: item.assetIds || [],
    content: item.content
  }, item.fill && item.fill.uploadComplete === false ? "PARTIAL" : "FILLED");

  return advance(job, true);
}

async function advance(job, withDelay) {
  job.idx += 1;
  if (job.idx >= job.items.length) {
    job.status = "done";
    job.nextAt = null;
    job.message = "Xong tất cả các nhóm.";
    await saveJob(job);
    return { ok: true };
  }
  let delay = 0;
  if (withDelay) {
    let quota = null;
    try { quota = await gApi(ENV.ENDPOINTS.GROUPS_QUOTA); } catch (_) {}
    delay = randomDelayMs(quota && quota.delayMinSec, quota && quota.delayMaxSec);
  }
  if (delay > 0) {
    job.status = "waiting";
    job.nextAt = Date.now() + delay;
    job.message = `Nghỉ ${Math.round(delay / 1000)} giây trước nhóm tiếp theo cho an toàn.`;
    await saveJob(job);
    await chrome.alarms.create(GROUP_ALARM, { when: job.nextAt });
  } else {
    job.status = "running";
    job.nextAt = null;
    await saveJob(job);
    runCurrentItem();
  }
  return { ok: true };
}

async function skipCurrent() {
  const job = await loadJob();
  if (!job || ["done", "stopped"].includes(job.status)) return { ok: false };
  const item = job.items[job.idx];
  if (item && item.state !== "posted") item.state = "skipped";
  await chrome.alarms.clear(GROUP_ALARM);
  // Nhóm bị bỏ qua chưa đăng gì nên không cần nghỉ
  return advance(job, false);
}

async function retryCurrent() {
  const job = await loadJob();
  if (!job || !["error", "awaitPost", "limit"].includes(job.status)) return { ok: false };
  job.status = "running";
  await saveJob(job);
  runCurrentItem();
  return { ok: true };
}

async function stopJob() {
  const job = await loadJob();
  await chrome.alarms.clear(GROUP_ALARM);
  if (!job) return { ok: true };
  job.items.forEach((it) => { if (["pending", "filling", "awaitPost"].includes(it.state)) it.state = "skipped"; });
  job.status = "stopped";
  job.nextAt = null;
  job.message = "Đã dừng.";
  await saveJob(job);
  return { ok: true };
}

async function clearJob() {
  const job = await loadJob();
  if (job && !["done", "stopped"].includes(job.status)) return { ok: false, error: "Lượt đăng chưa xong." };
  await chrome.storage.local.remove(GROUP_JOB_KEY);
  return { ok: true };
}

chrome.alarms.onAlarm.addListener(async (alarm) => {
  if (alarm.name !== GROUP_ALARM) return;
  const job = await loadJob();
  if (job && job.status === "waiting") {
    job.status = "running";
    job.nextAt = null;
    await saveJob(job);
    runCurrentItem();
  }
});

chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  const handlers = {
    GROUPS_SCRAPE: () => scrapeGroups(),
    GROUP_JOB_START: () => startGroupJob(msg.input),
    GROUP_JOB_POSTED: () => markCurrentPosted("manual"),
    GROUP_JOB_SKIP: () => skipCurrent(),
    GROUP_JOB_RETRY: () => retryCurrent(),
    GROUP_JOB_STOP: () => stopJob(),
    GROUP_JOB_CLEAR: () => clearJob(),
    GET_MY_TAB_ID: () => ({ ok: true, tabId: sender && sender.tab ? sender.tab.id : null }),
    // Từ content.js: khung đăng của nhóm đã đóng
    GROUP_COMPOSER_RESULT: async () => {
      const job = await loadJob();
      if (!job || job.id !== msg.jobId || job.idx !== msg.idx || job.status !== "awaitPost") return { ok: false };
      if (msg.posted) return markCurrentPosted("auto-detect");
      job.message = `Khung đăng ở "${job.items[job.idx].name}" đã đóng mà chưa thấy bấm Đăng. ` +
        "Nếu bạn đã đăng, bấm \"Tôi đã đăng\"; nếu chưa, bấm \"Điền lại\" hoặc \"Bỏ qua\".";
      await saveJob(job);
      return { ok: true };
    }
  };
  const h = handlers[msg && msg.type];
  if (!h) return false;
  Promise.resolve()
    .then(h)
    .then((r) => sendResponse(r || { ok: true }))
    .catch((e) => sendResponse({ ok: false, error: e.message || String(e) }));
  return true;
});
