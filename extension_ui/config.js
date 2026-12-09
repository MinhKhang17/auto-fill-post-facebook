// Cấu hình môi trường (ENV) cho Extension Kho Hàng FB
// BACKEND_URL CHỈ được đặt ở đây (popup không còn màn ⚙ để đổi).
// Đổi xong: bấm ↻ tải lại extension. Nếu đổi sang máy/cổng khác localhost:8080
// thì thêm địa chỉ đó vào "host_permissions" trong manifest.json.
const ENV = {
  BACKEND_URL: "http://localhost:8080",

  ENDPOINTS: {
    HEALTH:      "/api/health",
    PRODUCTS:    "/api/products",              // + ?status=READY
    DRAFT:       "/api/drafts",                // + ?productId={id}
    CONFIRM:     "/api/drafts/confirm",        // POST
    SELECTORS:   "/api/selectors",
    OPEN_FOLDER: "/api/assets/open-folder",    // POST + ?productId={id}
    SETTINGS:    "/api/settings"
  },

  // Số ảnh mỗi bài khi backend không trả imageTarget
  DEFAULT_IMAGE_TARGET: 4,
  // Cho thêm ảnh tối đa tới mức này
  MAX_IMAGE_COUNT: 10,
  // Từ mức này trở lên thì hiện cảnh báo vàng
  WARN_IMAGE_COUNT: 6,

  // Chờ tối đa bao lâu để Facebook tải xong ảnh (ms)
  UPLOAD_WAIT_TIMEOUT_MS: 45000,
  // Timeout cho mỗi request tới backend (ms)
  REQUEST_TIMEOUT_MS: 4000
};
