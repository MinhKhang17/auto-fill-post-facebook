# Kho Hàng FB — Chrome Extension (Manifest V3)

Extension nối với Java backend chạy local, bốc nội dung + ảnh từ kho, và điền vào khung đăng bài Facebook.

**Extension không bao giờ tự bấm Đăng.** Nó điền chữ và ảnh, chờ ảnh tải xong, rồi báo bạn tự bấm.

---

## 1. Cài vào Chrome

1. Mở `chrome://extensions/`
2. Bật **Chế độ dành cho nhà phát triển**
3. Bấm **Tải tiện ích đã giải nén** → chọn folder `kho-hang-fb-extension`

## 2. Đổi địa chỉ backend

Sửa `BACKEND_URL` trong `config.js`, hoặc bấm **⚙** trong popup để đổi nóng.

## 3. Backend phải bật CORS

Extension fetch từ trang `facebook.com`. Content script trong MV3 không có quyền cross-origin, nên backend phải cho phép:

```java
@Configuration
public class CorsConfig implements WebMvcConfigurer {
  @Override
  public void addCorsMappings(CorsRegistry r) {
    r.addMapping("/api/**")
     .allowedOrigins("https://www.facebook.com", "https://web.facebook.com")
     .allowedMethods("GET", "POST", "PUT", "DELETE");
  }
}
```

Phải phủ cả `/api/assets/{id}/raw`.

---

# HỢP ĐỒNG API

## A. Extension BẮT BUỘC cần (8 endpoint)

Chỉ cần 8 cái này là extension chạy được.

### A1. `GET /api/health`
Cho đèn trạng thái trong popup. Trả `200` với body gì cũng được.

### A2. `GET /api/products?status=READY`
Danh sách sản phẩm cho popup. Hỗ trợ thêm `&type=` và `&q=` cho trang quản lý.

```json
[
  {
    "id": 1,
    "name": "Cơm gà xối mỡ",
    "type": "FOOD",
    "status": "READY",
    "thumbUrl": "/api/assets/12/thumb",
    "assetCount": 10,
    "templateCount": 3,
    "lastPostedLabel": "hôm qua"
  }
]
```

* `thumbUrl` là **đường dẫn tương đối**. Extension tự ghép với `BACKEND_URL`.
* **Không trả base64.** 14 sản phẩm × 10 ảnh base64 ≈ 48 MB mỗi lần mở popup.
* `lastPostedLabel` là chuỗi người đọc được, backend tự định dạng.

### A3. `GET /api/drafts?productId={id}`
Endpoint quan trọng nhất. Một request trả về đủ mọi thứ popup cần.

```json
{
  "productId": 1,
  "templateId": 7,
  "imageTarget": 4,
  "variants": [
    "Mới ra lò Cơm gà xối mỡ 🔥\nGiá 45k — Bình Thạnh\n#comnhalam",
    "Vừa xong Cơm gà xối mỡ giòn rụm 🍗\n45k/phần — Bình Thạnh\n#comnhalam"
  ],
  "selected": [
    { "id": 12, "rawUrl": "/api/assets/12/raw", "thumbUrl": "/api/assets/12/thumb",
      "fileName": "comga-01.jpg", "mime": "image/jpeg" }
  ],
  "pool": [
    { "id": 31, "rawUrl": "/api/assets/31/raw", "thumbUrl": "/api/assets/31/thumb",
      "fileName": "comga-07.jpg", "mime": "image/jpeg" }
  ]
}
```

Bốn quy tắc backend phải giữ:

1. **`variants`** là nhiều bản nội dung đã giải Spintax + điền placeholder sẵn. Nút `↻ Đổi nội dung` xoay vòng mảng này **tại client**, không gọi server. Trả 2–4 bản.
2. **`selected`** là `imageTarget` ảnh được bốc theo luật ít dùng nhất:
   ```sql
   SELECT * FROM asset
   WHERE product_id = ? AND enabled = TRUE
   ORDER BY used_count ASC, last_used_at ASC NULLS FIRST, RAND()
   LIMIT ?
   ```
3. **`pool`** là ảnh còn lại, **đã sắp theo cùng thứ tự ưu tiên** (ít dùng nhất ở đầu). Nhờ vậy nút `↻` trên từng ảnh chỉ cần lấy phần tử đầu pool — đổi ảnh tức thì, không gọi mạng, vẫn giữ đúng luật không lặp.
4. **`fileName` bắt buộc.** Extension cần nó để tạo `new File([blob], fileName)`.

### A4. `GET /api/assets/{id}/raw`
Trả **byte ảnh thật**, `Content-Type: image/jpeg`. Extension fetch endpoint này rồi dựng `File` nạp vào Facebook.

Chỉ 4 ảnh thật sự dùng mới được fetch, không phải cả kho.

### A5. `GET /api/assets/{id}/thumb`
Ảnh nhỏ (khoảng 200px) cho lưới trong popup và trang quản lý. Hiện bằng `<img src>` nên browser tự cache.

### A6. `POST /api/drafts/confirm`
**Thiếu endpoint này là luật không lặp ảnh không hoạt động.**

```json
{
  "productId": 1,
  "templateId": 7,
  "assetIds": [19, 12, 31, 22],
  "text": "nội dung cuối cùng đã điền",
  "result": "FILLED"
}
```

`result` nhận 3 giá trị extension gửi:

| Giá trị | Nghĩa |
|---|---|
| `FILLED` | điền xong, ảnh đã tải đủ |
| `PARTIAL` | điền xong nhưng ảnh chưa chắc đủ |
| `FALLBACK_COPY` | người dùng dùng đường lùi copy tay |

Backend làm 3 việc với cả 3 giá trị trên:
* `UPDATE asset SET used_count = used_count + 1, last_used_at = NOW() WHERE id IN (:assetIds)`
* Tương tự cho `template` theo `templateId`
* Ghi một dòng `fill_log`

Tôi khuyên cập nhật cho cả 3 giá trị. Đếm hơi dư thì ảnh xoay nhanh hơn một chút — còn đếm thiếu thì ảnh lặp lại, và khách thấy ngay.

Extension **không gửi** `FAILED`. Khi điền lỗi, nó không gọi confirm.

`assetIds` theo **đúng thứ tự** người dùng sắp. Giữ nguyên, đừng sắp lại.

### A7. `POST /api/assets/open-folder?productId={id}`
Đường lùi khi điền lỗi. Backend chạy local nên mở được folder:

```java
Desktop.getDesktop().open(folderOfProduct);
```

Trả `200` nếu mở được.

### A8. `GET /api/selectors`
Cho bạn sửa selector khi Facebook đổi DOM, **không cần build lại extension**. Trả `200` với object rỗng `{}` cũng được — extension dùng mặc định.

```json
{
  "dialog": "[role=\"dialog\"]",
  "textbox": "[role=\"textbox\"][contenteditable=\"true\"]",
  "fileInput": "input[type=\"file\"][accept*=\"image\"]",
  "uploadedPreview": "img[src^=\"blob:\"]",
  "composerTriggerText": ["bạn đang nghĩ gì", "what's on your mind"],
  "photoButtonText": ["ảnh/video", "photo/video"]
}
```

`uploadedPreview` là selector dùng để **đếm ảnh Facebook đã tải xong**. Nếu đếm sai, popup sẽ nói *"không đếm được ảnh đã tải"* thay vì báo đủ sai sự thật.

---

## B. Trang quản lý cần thêm (chỉ web UI dùng)

| Method | Path | Việc |
|---|---|---|
| `GET` | `/api/products/{id}` | chi tiết: attributes + templates + assets |
| `POST` | `/api/products` | tạo sản phẩm |
| `PUT` | `/api/products/{id}` | sửa |
| `DELETE` | `/api/products/{id}` | xoá |
| `PUT` | `/api/products/{id}/attributes` | thay cả bộ thuộc tính |
| `POST` | `/api/products/{id}/templates` | thêm mẫu title |
| `PUT` | `/api/templates/{id}` | sửa mẫu |
| `DELETE` | `/api/templates/{id}` | xoá mẫu |
| `GET` | `/api/templates/shared` | mẫu dùng chung (`product_id IS NULL`) |
| `POST` | `/api/products/{id}/assets` | upload ảnh (multipart) |
| `POST` | `/api/assets/import-folder` | quét folder `{ "path": "..." }` |
| `PUT` | `/api/assets/{id}` | `{ enabled, sortOrder, groupName }` |
| `DELETE` | `/api/assets/{id}` | xoá ảnh |
| `GET` | `/api/settings` | đọc cài đặt |
| `PUT` | `/api/settings` | lưu cài đặt |
| `POST` | `/api/backup` | sao lưu ngay |

### Hai bẫy khi làm upload

```yaml
spring:
  servlet:
    multipart:
      max-file-size: 20MB
      max-request-size: 100MB
```

Mặc định Spring chỉ nhận **1MB**. Ảnh điện thoại 5MB. Không đặt hai dòng này thì upload từ điện thoại lỗi ngay lần đầu.

Và **resize ngay khi import** (1200px, JPEG 80) — từ 4MB xuống còn khoảng 250KB.

---

## C. Những gì đã BỎ

| Đã xoá | Vì sao |
|---|---|
| `simulateHumanHoverAndClick()` | `btn.click()` vẫn tạo event `isTrusted = false`. Facebook đọc được flag đó. Mô phỏng chuột không che được gì — chỉ thêm rủi ro khoá tài khoản mà không có tác dụng. |
| `AUTO_CLICK_POST` + delay | như trên |
| `chrome.alarms` + `/api/schedules/next-due` | gọi backend 1440 lần/ngày để chờ tính năng chưa tồn tại |
| `AUTO_OPEN_FB_ON_SCHEDULE` | tự mở Facebook và tự điền khi không có người ngồi máy |
| `/api/schedules/{id}/confirm` | thay bằng `/api/drafts/confirm` |
| `base64` trong response | 48 MB mỗi lần mở popup; thay bằng `rawUrl` / `thumbUrl` |
| `sleep(1400)` cố định | thay bằng đếm preview thật trong khung đăng |
| quyền `alarms`, `notifications`, `tabs` | không còn dùng |

`host_permissions` và `content_scripts` đã đổi từ `www.facebook.com` sang `*.facebook.com`, vì code cũ query cả `web.facebook.com` mà manifest không khai.

---

## D. Luồng chạy

```
Popup mở
  → GET /api/products?status=READY
Chọn sản phẩm
  → GET /api/drafts?productId=1
  → xem trước chữ + 4 ảnh
  → ↻ đổi chữ / ↻ đổi từng ảnh / ✕ bỏ / + thêm   (toàn bộ ở client)
Bấm "Điền vào bài đăng"
  → content script mở khung đăng
  → fetch rawUrl của các ảnh đã chọn
  → gom vào MỘT DataTransfer, gán MỘT lần
  → điền chữ
  → đếm preview thật, báo tiến độ về popup
  → POST /api/drafts/confirm
BẠN tự bấm Đăng
```
