// Cấu hình môi trường (ENV) cho Extension Kho Hàng FB
// BACKEND_URL CHỈ được đặt ở đây (popup không còn màn ⚙ để đổi).
// Đổi xong: bấm ↻ tải lại extension.
// VPS: "http://<IP-VPS>:8081". manifest.json đã cho phép mọi máy ở cổng 8081
// (http://*:8081/*); đổi sang tên miền/cổng khác thì thêm vào "host_permissions".
const ENV = {
  BACKEND_URL: "https://api.zpantry.io.vn/",  // <IP-VPS>:8081 hoặc tên miền/cổng khác

  ENDPOINTS: {
    HEALTH:      "/api/health",
    PRODUCTS:    "/api/products",              // + ?status=READY
    DRAFT:       "/api/drafts",                // + ?productId={id}
    CONFIRM:     "/api/drafts/confirm",        // POST
    SELECTORS:   "/api/selectors",
    OPEN_FOLDER: "/api/assets/open-folder",    // POST + ?productId={id}
    SETTINGS:    "/api/settings",
    GROUPS:        "/api/groups",              // + ?enabled=true
    GROUPS_IMPORT: "/api/groups/import",       // POST danh sách nhóm vừa quét
    GROUPS_QUOTA:  "/api/groups/quota"         // giới hạn/ngày + khoảng nghỉ
  },

  // Trang Facebook liệt kê mọi nhóm bạn đã tham gia
  GROUPS_JOINED_URL: "https://www.facebook.com/groups/joins/?nav_source=tab",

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
