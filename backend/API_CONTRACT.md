# Hợp đồng API — Kho Hàng FB Backend

Spring Boot 4.2.0 · Java 21 · H2 file · chạy ở `http://localhost:8080`

Tổng cộng **27 endpoint**. Nhóm A (8 cái) là tối thiểu để extension chạy. Nhóm B (19 cái) cho trang quản lý.

---

## 0. Quy ước chung

### Định dạng
* Base path: `/api`
* Request và response đều `application/json; charset=UTF-8`, trừ upload (`multipart/form-data`) và ảnh (`image/jpeg`).
* Thời gian: ISO-8601 **không timezone**, giờ địa phương — `2026-12-08T17:20:00`
* ID: `Long`
* Đường dẫn ảnh trả về dạng **tương đối** (`/api/assets/12/raw`). Client tự ghép với base URL.

### Mô hình lỗi
Mọi lỗi dùng một dạng duy nhất:

```json
{
  "timestamp": "2026-12-08T17:20:00",
  "status": 400,
  "error": "VALIDATION_FAILED",
  "message": "Dữ liệu không hợp lệ",
  "fields": { "name": "không được để trống" }
}
```

`fields` chỉ có khi lỗi validation. Viết một `@RestControllerAdvice` xử lý tập trung.

### Mã lỗi dùng trong `error`

| Mã | HTTP | Khi nào |
|---|---|---|
| `VALIDATION_FAILED` | 400 | DTO không qua `@Valid` |
| `SPINTAX_UNBALANCED` | 400 | mẫu title có `{` `}` không khớp |
| `NOT_READY` | 400 | sản phẩm thiếu ảnh hoặc thiếu mẫu |
| `ASSET_NOT_IN_PRODUCT` | 400 | `assetIds` không thuộc `productId` |
| `PATH_NOT_ALLOWED` | 400 | import-folder ngoài `app.import-allowed-roots` |
| `NOT_FOUND` | 404 | không có bản ghi |
| `UNSUPPORTED_MEDIA` | 415 | file upload không phải ảnh |
| `PAYLOAD_TOO_LARGE` | 413 | vượt `max-file-size` |
| `IO_ERROR` | 500 | lỗi đọc/ghi file |

### Enum

```
Product.type     : FOOD | HOUSE | SECONDHAND
Product.status   : DRAFT | READY | HIDDEN
readiness        : READY | MISSING_IMAGE | MISSING_TEMPLATE | DRAFT | HIDDEN
FillLog.result   : FILLED | PARTIAL | FALLBACK_COPY
watermarkPosition: TOP_LEFT | TOP_RIGHT | BOTTOM_LEFT | BOTTOM_RIGHT
```

### CORS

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

Phải phủ cả `/api/assets/{id}/raw`. Trang quản lý ở `localhost:8080` là same-origin, không cần CORS.

---

# NHÓM A — Extension bắt buộc cần

## A1. `GET /api/health`

**Request:** không có tham số.

**Response 200**
```json
{
  "status": "UP",
  "version": "1.0.0",
  "productCount": 14,
  "assetCount": 132
}
```

Popup chỉ cần HTTP 200 để bật đèn xanh. Body là thông tin thêm.

---

## A2. `GET /api/products`

**Query params** (tất cả tùy chọn)

| Tham số | Kiểu | Mặc định | Nghĩa |
|---|---|---|---|
| `status` | enum | — | lọc theo trạng thái người dùng đặt |
| `type` | enum | — | lọc theo loại hàng |
| `q` | string | — | tìm trong `name`, không phân biệt hoa thường |

**Quy tắc quan trọng:** khi `status=READY`, chỉ trả sản phẩm **vừa** có `status = READY` **vừa** qua kiểm tra sẵn sàng (có ≥1 ảnh `enabled` và ≥1 mẫu `enabled` dùng được). Popup gọi đúng cách này, nên nó không bao giờ thấy sản phẩm thiếu ảnh.

Trang quản lý gọi không có `status` để lấy tất cả kèm nhãn `readiness`.

**Response 200**
```json
[
  {
    "id": 1,
    "name": "Cơm gà xối mỡ",
    "type": "FOOD",
    "status": "READY",
    "readiness": "READY",
    "thumbUrl": "/api/assets/12/thumb",
    "assetCount": 10,
    "enabledAssetCount": 9,
    "templateCount": 3,
    "lastPostedAt": "2026-12-07T11:20:00",
    "lastPostedLabel": "hôm qua"
  }
]
```

`thumbUrl` lấy từ ảnh có `sortOrder` nhỏ nhất và `enabled = true`. Nếu không có ảnh thì trả `null`.

`lastPostedLabel` do backend định dạng sẵn: `"hôm nay"`, `"hôm qua"`, `"3 ngày trước"`, `"chưa đăng"`.

**Không trả `base64`.** 14 sản phẩm × 10 ảnh base64 ≈ 48 MB mỗi lần mở popup.

---

## A3. `GET /api/drafts`

Endpoint quan trọng nhất. Một request trả đủ mọi thứ popup cần — không có request thứ hai.

**Query params**

| Tham số | Kiểu | Bắt buộc | Mặc định |
|---|---|---|---|
| `productId` | Long | có | — |
| `imageCount` | int | không | `setting.defaultImageCount` (4) |

**Response 200**
```json
{
  "productId": 1,
  "productName": "Cơm gà xối mỡ",
  "templateId": 7,
  "imageTarget": 4,
  "variants": [
    "Mới ra lò Cơm gà xối mỡ 🔥\nGiá 45k — Bình Thạnh\n#comnhalam #binhthanh",
    "Vừa xong Cơm gà xối mỡ giòn rụm 🍗\nGiá 45k — Bình Thạnh\n#comnhalam #binhthanh",
    "Cơm gà xối mỡ vừa ra lò 🔥\nChỉ 45k — Bình Thạnh\n#comnhalam #binhthanh"
  ],
  "selected": [
    {
      "id": 12,
      "rawUrl": "/api/assets/12/raw",
      "thumbUrl": "/api/assets/12/thumb",
      "fileName": "comga-01.jpg",
      "mime": "image/jpeg",
      "usedCount": 0,
      "lastUsedAt": null
    }
  ],
  "pool": [
    {
      "id": 31,
      "rawUrl": "/api/assets/31/raw",
      "thumbUrl": "/api/assets/31/thumb",
      "fileName": "comga-07.jpg",
      "mime": "image/jpeg",
      "usedCount": 1,
      "lastUsedAt": "2026-12-05T10:00:00"
    }
  ]
}
```

**Response 400** khi sản phẩm chưa sẵn sàng
```json
{
  "timestamp": "2026-12-08T17:20:00",
  "status": 400,
  "error": "NOT_READY",
  "message": "Sản phẩm thiếu ảnh hoặc thiếu mẫu title"
}
```

### Bốn quy tắc backend phải giữ

**1. `variants` — 2 đến 4 bản nội dung đã render xong**

Mỗi phần tử đã giải Spintax **và** điền placeholder. Nút `↻ Đổi nội dung` xoay vòng mảng này ở client, **không gọi server**.

Cách sinh:
* Lấy tối đa 3 mẫu `enabled`, ưu tiên `used_count` thấp nhất
* Nếu chỉ có 1 mẫu: render mẫu đó 3 lần với 3 seed Spintax khác nhau, rồi lọc trùng
* `templateId` trả về là mẫu của `variants[0]`

**2. `selected` — bốc theo luật ít dùng nhất**

```sql
SELECT * FROM asset
WHERE product_id = :pid AND enabled = TRUE
ORDER BY used_count ASC,
         last_used_at ASC NULLS FIRST,
         RAND()
LIMIT :imageCount
```

Chỉ một `ORDER BY`. Không cần viết code chọn lọc.

Vì sao không random thuần: bốc 4 trong 10 ngẫu nhiên → kỳ vọng `4 × 4/10 = 1,6` ảnh trùng với bài trước. Khách thấy ngay.

**3. `pool` — ảnh còn lại, sắp theo CÙNG thứ tự ưu tiên**

Cùng `ORDER BY` như trên, loại các `id` đã vào `selected`, không `LIMIT`.

Đây là điểm mấu chốt: nhờ pool đã sắp sẵn, nút `↻` trên từng ảnh chỉ cần lấy **phần tử đầu pool**. Đổi ảnh tức thì, không gọi mạng, mà vẫn giữ đúng luật không lặp.

**4. `fileName` bắt buộc**

Extension cần nó để `new File([blob], fileName)`. Thiếu thì ảnh lên Facebook không có tên.

**Endpoint này KHÔNG cập nhật `used_count`.** Bốc xong người dùng còn sửa, còn đổi, còn có thể huỷ. Việc đếm nằm ở A6.

---

## A4. `GET /api/assets/{id}/raw`

Trả **byte ảnh thật**. Extension fetch endpoint này rồi dựng `File` nạp vào Facebook.

**Response 200**
```
Content-Type: image/jpeg
Content-Length: 248331
Cache-Control: public, max-age=31536000, immutable
ETag: "a12f-248331"
```
Body: byte ảnh. Không phải JSON.

`immutable` an toàn vì nội dung của một `id` không bao giờ đổi — sửa ảnh thì tạo `id` mới.

**Response 404** khi không có bản ghi hoặc file đã mất trên đĩa.

Chỉ 4 ảnh thật sự dùng mới được fetch, không phải cả kho.

---

## A5. `GET /api/assets/{id}/thumb`

**Query params**

| Tham số | Kiểu | Mặc định |
|---|---|---|
| `w` | int | 200 |

Sinh lần đầu rồi cache ra đĩa tại `app.thumb-dir` dưới tên `{id}_{w}.jpg`. Lần sau đọc file cache.

Headers giống A4. Popup hiện bằng `<img src>` nên browser tự cache luôn.

---

## A6. `POST /api/drafts/confirm`

**Thiếu endpoint này thì luật không lặp ảnh không hoạt động.** `used_count` không bao giờ tăng, ảnh bốc mãi mãi ngẫu nhiên thuần.

**Request body**
```json
{
  "productId": 1,
  "templateId": 7,
  "assetIds": [19, 12, 31, 22],
  "text": "Mới ra lò Cơm gà xối mỡ 🔥\nGiá 45k — Bình Thạnh",
  "result": "FILLED"
}
```

| Field | Kiểu | Bắt buộc | Ghi chú |
|---|---|---|---|
| `productId` | Long | có | |
| `templateId` | Long | không | `null` nếu người dùng tự viết tay |
| `assetIds` | Long[] | có | **theo đúng thứ tự người dùng sắp** — giữ nguyên, đừng sắp lại |
| `text` | string | không | nội dung cuối cùng, để ghi log |
| `result` | enum | có | `FILLED` / `PARTIAL` / `FALLBACK_COPY` |

Ý nghĩa `result` do extension gửi:

| Giá trị | Nghĩa |
|---|---|
| `FILLED` | điền xong, đếm được đủ ảnh đã tải |
| `PARTIAL` | điền xong nhưng ảnh chưa chắc đủ |
| `FALLBACK_COPY` | người dùng dùng đường lùi copy tay |

Extension **không gửi** `FAILED`. Khi điền lỗi, nó không gọi endpoint này.

**Backend làm 4 việc, với cả 3 giá trị `result`:**

```sql
UPDATE asset
   SET used_count = used_count + 1, last_used_at = NOW()
 WHERE id IN (:assetIds);

UPDATE template
   SET used_count = used_count + 1, last_used_at = NOW()
 WHERE id = :templateId;

UPDATE product
   SET last_posted_at = NOW()
 WHERE id = :productId;

INSERT INTO fill_log (product_id, template_id, asset_ids, text, result, created_at)
VALUES (...);
```

`asset_ids` lưu dạng CSV theo thứ tự nhận được.

Tôi khuyên đếm cho cả 3 giá trị. Đếm hơi dư thì ảnh xoay nhanh hơn một chút. Đếm thiếu thì ảnh lặp lại, và khách nhận ra ngay.

**Chống đếm hai lần.** Extension có cơ chế inject lại content script rồi gửi lại, nên cùng một lần điền có thể gọi confirm hai lần. Bỏ qua request nếu trong `fill_log` đã có dòng cùng `product_id` + cùng `asset_ids` + cùng `result` trong **60 giây** gần nhất.

**Response 200**
```json
{
  "ok": true,
  "fillLogId": 88,
  "updatedAssets": 4,
  "updatedTemplate": true,
  "duplicateIgnored": false,
  "productLastPostedAt": "2026-12-08T17:20:00"
}
```

**Response 400** khi `assetIds` không thuộc sản phẩm
```json
{ "status": 400, "error": "ASSET_NOT_IN_PRODUCT",
  "message": "Ảnh 55 không thuộc sản phẩm 1" }
```

---

## A7. `POST /api/assets/open-folder`

Đường lùi khi điền lỗi: mở folder ảnh để người dùng kéo tay vào.

**Query params:** `productId` (Long, bắt buộc)

**Request body:** không có.

**Xử lý**
```java
Desktop.getDesktop().open(folderOfProduct);
```

**Response 200**
```json
{ "ok": true, "path": "D:\\personal\\...\\images\\1" }
```

**Response 200 khi không mở được** (headless, hoặc Desktop không hỗ trợ)
```json
{ "ok": false, "path": "D:\\personal\\...\\images\\1",
  "message": "Không mở được cửa sổ thư mục" }
```

Trả 200 kèm `ok: false` chứ không phải 500 — client vẫn cần biết `path` để hiện cho người dùng.

**Bắt buộc chặn theo IP.** Endpoint này chạy lệnh trên desktop. CORS cho phép origin `facebook.com`, nhưng origin không phải IP nguồn. Thêm kiểm tra:

```java
if (!request.getRemoteAddr().matches("127\\.0\\.0\\.1|0:0:0:0:0:0:0:1|::1")) {
    throw new AccessDeniedException("Chỉ cho phép từ localhost");
}
```

---

## A8. `GET /api/selectors`

Cho bạn sửa selector khi Facebook đổi DOM, **không cần build lại extension**.

**Response 200**
```json
{
  "dialog": "[role=\"dialog\"]",
  "textbox": "[role=\"textbox\"][contenteditable=\"true\"]",
  "fileInput": "input[type=\"file\"][accept*=\"image\"]",
  "uploadedPreview": "img[src^=\"blob:\"]",
  "composerTriggerText": ["bạn đang nghĩ gì", "what's on your mind", "tạo bài viết"],
  "photoButtonText": ["ảnh/video", "photo/video", "thêm ảnh"]
}
```

Trả `{}` cũng được — extension dùng bộ mặc định có sẵn trong `content.js`.

Lưu trong bảng `setting` dưới một khoá JSON, ví dụ `fb_selectors`.

`uploadedPreview` là selector dùng để **đếm ảnh Facebook đã tải xong**. Nếu nó sai, popup sẽ nói *"không đếm được ảnh đã tải"* thay vì báo đủ sai sự thật.

**`PUT /api/selectors`** — nhận đúng object trên, ghi vào `setting`. Response 200 trả lại object.

---

# NHÓM B — Trang quản lý

## B1. `GET /api/products/{id}`

Chi tiết đầy đủ cho màn B. Một request lấy hết, không gọi thêm.

**Response 200**
```json
{
  "id": 1,
  "name": "Cơm gà xối mỡ",
  "type": "FOOD",
  "status": "READY",
  "readiness": "READY",
  "note": "nấu sáng, bán 10h–13h",
  "lastPostedAt": "2026-12-07T11:20:00",
  "createdAt": "2026-11-20T08:00:00",
  "updatedAt": "2026-12-07T11:20:00",

  "attributes": {
    "gia": "45",
    "khau_phan": "1 người",
    "khu_vuc": "Bình Thạnh"
  },

  "templates": [
    {
      "id": 7,
      "productId": 1,
      "title": "{Mới ra lò|Vừa xong} {{ten}} 🔥\nGiá {{gia}}k — {{khu_vuc}}",
      "hashtags": "#comnhalam #binhthanh",
      "enabled": true,
      "usedCount": 5,
      "lastUsedAt": "2026-12-07T11:20:00",
      "charCount": 78
    }
  ],

  "assets": [
    {
      "id": 12,
      "fileName": "comga-01.jpg",
      "mime": "image/jpeg",
      "width": 1200,
      "height": 900,
      "bytes": 248331,
      "groupName": "bộ sáng",
      "sortOrder": 1,
      "enabled": true,
      "usedCount": 3,
      "lastUsedAt": "2026-12-05T10:00:00",
      "usedRecently": true,
      "thumbUrl": "/api/assets/12/thumb",
      "rawUrl": "/api/assets/12/raw"
    }
  ]
}
```

`usedRecently = true` khi `last_used_at` trong `setting.noRepeatAssetDays` ngày gần nhất. Dùng để vẽ viền đỏ. Backend tính sẵn, client không phải so ngày.

`charCount` là độ dài sau khi render — tiện cho ô đếm ký tự.

`assets` sắp theo `sortOrder ASC, id ASC`.

**Response 404** `NOT_FOUND`

---

## B2. `POST /api/products`

**Request body**
```json
{
  "name": "Cơm gà xối mỡ",
  "type": "FOOD",
  "status": "DRAFT",
  "note": ""
}
```

| Field | Kiểu | Bắt buộc | Validation |
|---|---|---|---|
| `name` | string | có | `@NotBlank @Size(max=200)` |
| `type` | enum | có | `FOOD` / `HOUSE` / `SECONDHAND` |
| `status` | enum | không | mặc định `DRAFT` |
| `note` | string | không | `@Size(max=2000)` |

**Response 201**
```
Location: /api/products/1
```
Body: giống B1.

**Response 400**
```json
{ "status": 400, "error": "VALIDATION_FAILED",
  "message": "Dữ liệu không hợp lệ",
  "fields": { "name": "không được để trống" } }
```

---

## B3. `PUT /api/products/{id}`

Request giống B2. Thay toàn bộ 4 field — field nào không gửi thì về mặc định, nên client luôn gửi đủ.

Không sửa `attributes` / `templates` / `assets` qua đây. Mỗi loại có endpoint riêng.

**Response 200** giống B1. **404** nếu không có.

---

## B4. `DELETE /api/products/{id}`

**Response 204** không body.

Tác dụng phụ:
* Xoá bản ghi `product_attribute`, `template`, `asset` của sản phẩm
* **File ảnh trên đĩa chuyển sang `app.deleted-dir`**, không xoá hẳn

Dùng cách ít phá hoại nhất. Xoá nhầm sản phẩm 10 ảnh thì vẫn lấy lại được từ `images/_deleted/`.

---

## B5. `PUT /api/products/{id}/attributes`

Thay **cả bộ**. Khoá không có trong request sẽ bị xoá. Đơn giản hơn CRUD từng dòng, và khớp với cách UI làm việc (sửa bảng rồi lưu một lần).

**Request body** — map phẳng
```json
{
  "gia": "45",
  "khau_phan": "1 người",
  "khu_vuc": "Bình Thạnh"
}
```

Validation từng cặp:
* Khoá: khớp `^[a-z0-9_]{1,50}$`
* Giá trị: `@Size(max=500)`

**Ràng buộc khoá quan trọng.** Khoá trở thành tên placeholder `{{gia}}`. Cho phép dấu cách hoặc chữ hoa sẽ làm mẫu title không khớp. Chặn ngay ở đây.

**Response 200** trả lại chính map đó.

**Response 400**
```json
{ "status": 400, "error": "VALIDATION_FAILED",
  "fields": { "Khu Vuc": "khoá chỉ gồm a-z, 0-9 và _" } }
```

---

## B6. `GET /api/templates/shared`

Mẫu dùng chung — `product_id IS NULL`.

**Response 200** mảng template object như trong B1, `productId` là `null`.

---

## B7. `POST /api/products/{id}/templates`

**Request body**
```json
{
  "title": "{Mới ra lò|Vừa xong} {{ten}} 🔥\nGiá {{gia}}k — {{khu_vuc}}",
  "hashtags": "#comnhalam #binhthanh",
  "enabled": true
}
```

| Field | Kiểu | Bắt buộc | Validation |
|---|---|---|---|
| `title` | string | có | `@NotBlank @Size(max=2000)` + Spintax cân bằng |
| `hashtags` | string | không | `@Size(max=500)` |
| `enabled` | bool | không | mặc định `true` |

**Response 201** template object.

**Response 400** khi Spintax lệch dấu
```json
{ "status": 400, "error": "SPINTAX_UNBALANCED",
  "message": "Dấu { } không khớp ở vị trí 32" }
```

Kiểm tra bằng bộ đếm: `{` tăng, `}` giảm, không bao giờ âm, cuối chuỗi phải bằng 0.

Để tạo mẫu **dùng chung**, gọi `POST /api/templates` với cùng body — `product_id` để `NULL`.

---

## B8. `PUT /api/templates/{id}`

Request giống B7. **Response 200** template object. **404** nếu không có.

## B9. `DELETE /api/templates/{id}`

**Response 204**. Không ảnh hưởng `fill_log` cũ (lưu `template_id` dạng số, cho phép trỏ tới bản ghi đã xoá).

---

## B10. `POST /api/templates/preview`

Cho **Khung xem trước** và nút `↻ Sinh bản khác` ở màn B. Render mà không lưu gì.

**Request body**
```json
{
  "productId": 1,
  "title": "{Mới ra lò|Vừa xong} {{ten}} 🔥\nGiá {{gia}}k — {{khu_vuc}}",
  "hashtags": "#comnhalam #binhthanh"
}
```

`title` là nội dung **đang gõ trong ô**, chưa lưu. Nên endpoint này nhận text trực tiếp, không nhận `templateId`.

**Response 200**
```json
{
  "text": "Mới ra lò Cơm gà xối mỡ 🔥\nGiá 45k — Bình Thạnh\n#comnhalam #binhthanh",
  "charCount": 92,
  "unknownPlaceholders": ["khuyen_mai"]
}
```

`unknownPlaceholders` là các `{{...}}` không tìm thấy trong `attributes`. Chúng được thay bằng **chuỗi rỗng**, và UI hiện cảnh báo vàng.

Đây là chi tiết quan trọng: để `{{gia}}` lọt lên bài đăng thật thì rất xấu. Thay rỗng + cảnh báo là cách an toàn.

---

## B11. `POST /api/products/{id}/assets`

Upload ảnh. `multipart/form-data`.

**Form fields**

| Field | Kiểu | Bắt buộc |
|---|---|---|
| `files` | file[] (lặp lại) | có |
| `groupName` | string | không |

**Pipeline xử lý từng file**
1. Kiểm mime thật (đọc magic bytes, không tin `Content-Type`) → không phải ảnh thì `rejected`
2. Resize về `setting.resizeWidth` (1200), giữ tỉ lệ, JPEG `setting.jpegQuality` (80)
3. Đóng watermark nếu `setting.watermarkEnabled`
4. Tính dHash 64 bit
5. So với `phash` các ảnh đã có **cùng sản phẩm** — khoảng cách Hamming ≤ 5 thì xếp vào `duplicates`, không lưu
6. Ghi file vào `{image-root}/{productId}/`, insert bản ghi

**Response 201**
```json
{
  "added": [
    { "id": 45, "fileName": "comga-11.jpg", "bytes": 238104,
      "width": 1200, "height": 900,
      "thumbUrl": "/api/assets/45/thumb", "rawUrl": "/api/assets/45/raw" }
  ],
  "duplicates": [
    { "fileName": "IMG_2831.jpg", "existingAssetId": 12,
      "message": "Trùng với ảnh đã có" }
  ],
  "rejected": [
    { "fileName": "note.heic", "reason": "Định dạng không hỗ trợ" }
  ]
}
```

Ba nhóm riêng biệt là cần thiết. Upload 20 ảnh mà 3 trùng, 1 lỗi — người dùng phải biết cái nào.

**Response 413** `PAYLOAD_TOO_LARGE` khi vượt `max-file-size`.

---

## B12. `POST /api/assets/import-folder`

Quét một folder trên máy thay vì upload từng file.

**Request body**
```json
{
  "productId": 1,
  "path": "D:/personal/anh-mon-an/com-ga",
  "groupName": "bộ sáng"
}
```

**Response 200** giống B11.

**Bắt buộc chặn path traversal.** `path` do người dùng nhập, và backend đọc ổ đĩa. Kiểm tra:

```java
Path real = Paths.get(path).toRealPath();
boolean ok = allowedRoots.stream()
    .map(r -> Paths.get(r).toAbsolutePath().normalize())
    .anyMatch(real::startsWith);
if (!ok) throw new PathNotAllowedException();
```

`allowedRoots` lấy từ `app.import-allowed-roots` trong `application.yml`.

**Response 400**
```json
{ "status": 400, "error": "PATH_NOT_ALLOWED",
  "message": "Chỉ cho phép import từ: D:/personal, C:/Users" }
```

Không có kiểm tra này thì `path = "C:/Windows/System32"` sẽ được quét.

---

## B13. `PUT /api/assets/{id}`

Sửa một ảnh. **Partial** — field `null` nghĩa là giữ nguyên.

**Request body**
```json
{
  "enabled": false,
  "sortOrder": 3,
  "groupName": "bộ chiều"
}
```

**Response 200** asset object như trong B1.

Đây là nút **con mắt** ở màn B — bật/tắt ảnh khỏi vòng bốc. Không phải chọn ảnh cho một bài cụ thể.

---

## B14. `PUT /api/products/{id}/assets/order`

Kéo-thả đổi thứ tự. Một request cho cả lưới, không phải N request.

**Request body**
```json
{ "assetIds": [19, 12, 31, 22] }
```

Backend gán `sort_order = 1, 2, 3, ...` theo đúng thứ tự mảng.

**Response 204**.

**Response 400** `ASSET_NOT_IN_PRODUCT` nếu có id lạ.

---

## B15. `DELETE /api/assets/{id}`

**Response 204**. File chuyển sang `app.deleted-dir`, không xoá hẳn. Thumbnail cache bị xoá.

---

## B16. `GET /api/settings`

**Response 200**
```json
{
  "imageRoot": "D:\\personal\\...\\images",
  "backupDir": "D:\\personal\\...\\backup",

  "defaultImageCount": 4,
  "warnImageCount": 6,
  "maxImageCount": 10,
  "noRepeatAssetDays": 7,
  "noRepeatTemplateDays": 3,

  "resizeWidth": 1200,
  "jpegQuality": 80,

  "watermarkEnabled": false,
  "watermarkText": "",
  "watermarkPosition": "BOTTOM_RIGHT",

  "lastBackupAt": "2026-12-07T22:10:00",

  "stats": {
    "productCount": 14,
    "assetCount": 132,
    "diskBytes": 39845120
  }
}
```

`imageRoot`, `backupDir`, `lastBackupAt`, `stats` là **chỉ đọc**. `imageRoot` và `backupDir` đến từ `application.yml`, đổi phải khởi động lại.

## B17. `PUT /api/settings`

**Partial.** Chỉ nhận các khoá ghi được:

```json
{ "defaultImageCount": 5, "noRepeatAssetDays": 10 }
```

Validation:
* `defaultImageCount` : 1–`maxImageCount`
* `warnImageCount` : 1–`maxImageCount`
* `maxImageCount` : 1–20
* `noRepeatAssetDays`, `noRepeatTemplateDays` : 0–365
* `resizeWidth` : 400–4000
* `jpegQuality` : 40–100

Gửi khoá chỉ đọc → bỏ qua im lặng, không báo lỗi.

**Response 200** trả lại object đầy đủ như B16.

---

## B18. `POST /api/backup`

**Request body:** không có.

Nén `./data` (file H2) + `app.image-root` ra `app.backup-dir`.

**Response 200**
```json
{
  "ok": true,
  "file": "kho-2026-12-08-2142.tgz",
  "bytes": 41234567,
  "at": "2026-12-08T21:42:00"
}
```

**Lưu ý về H2.** File H2 đang mở không nên nén trực tiếp. Chạy `BACKUP TO 'file.zip'` của H2 trước, rồi nén file đó cùng folder ảnh:

```sql
BACKUP TO './backup/h2-snapshot.zip'
```

## B19. `PUT /api/selectors`

Nhận đúng object ở A8, ghi vào `setting`. **Response 200** trả lại object.

---

# 5 THUẬT TOÁN BẠN PHẢI TỰ VIẾT

Bốn endpoint quan trọng nhất đều dựa vào mấy hàm này. Viết xong chúng thì phần còn lại chỉ là CRUD.

## 5.1 Giải Spintax

`String renderSpintax(String input, Random rnd)`

Giải `{a|b|c}` → chọn ngẫu nhiên một nhánh. **Phải hỗ trợ lồng nhau.**

Cách làm: đệ quy xuống từ trong ra ngoài. Tìm cặp `{...}` **trong cùng nhất** (không chứa `{` nào khác), chọn một nhánh, thay vào, lặp lại cho tới khi không còn `{`.

Tách nhánh bằng `|` nhưng **chỉ ở mức ngoài cùng** của cặp đó — ở cặp trong cùng thì không còn lồng, nên `split("\\|")` là đủ.

Ca kiểm thử:

| Vào | Ra |
|---|---|
| `{a\|b}` | `a` hoặc `b` |
| `{a\|{b\|c}}` | `a`, `b` hoặc `c` |
| `x{\|y}` | `x` hoặc `xy` (nhánh rỗng hợp lệ) |
| `{a}` | `a` |
| `không có ngoặc` | giữ nguyên |
| `{a\|b` | ném `SpintaxUnbalancedException` |

Nhánh rỗng là hợp lệ và hữu ích: `Cơm gà{| xối mỡ}` cho hai kết quả.

## 5.2 Điền placeholder

`RenderResult fillPlaceholders(String input, Product p, Map<String,String> attrs)`

Thay `{{khoa}}` bằng giá trị.

Nguồn giá trị:
* `{{ten}}` → `product.name` (đặc biệt, không nằm trong attributes)
* còn lại → `attrs.get(khoa)`

Không tìm thấy → thay bằng **chuỗi rỗng**, và thêm khoá đó vào `unknownPlaceholders`.

Trả về cả text và danh sách khoá thiếu, để B10 báo cảnh báo.

### Thứ tự gọi — quan trọng

```
renderSpintax(title)  →  fillPlaceholders(kết quả)
```

**Spintax trước, placeholder sau.** Nếu làm ngược, một giá trị thuộc tính có chứa `{` sẽ bị hiểu là Spintax.

Ví dụ hỏng khi làm ngược: `khuyen_mai = "mua 2 {tặng 1}"` → placeholder điền trước → spintax thấy `{tặng 1}` → biến thành `tặng 1`, mất chữ "mua 2".

## 5.3 dHash để chống trùng ảnh

`long dHash(BufferedImage img)`

1. Resize về **9 × 8** pixel
2. Chuyển thang xám
3. Với mỗi hàng, so 8 cặp pixel kề nhau: `pixel[x] > pixel[x+1]` → bit `1`, ngược lại `0`
4. 8 hàng × 8 bit = **64 bit** gói vào một `long`

Lưu dạng hex 16 ký tự vào cột `asset.phash`.

So sánh:
```java
int distance = Long.bitCount(hashA ^ hashB);
boolean duplicate = distance <= 5;
```

Ngưỡng 5 là chỗ bắt đầu tốt. Thấp hơn thì bỏ sót ảnh gần giống; cao hơn thì báo trùng oan hai món nhìn giống nhau.

Chỉ so trong **cùng một sản phẩm**. So toàn kho sẽ chậm và báo trùng sai (hai món cùng đĩa trắng).

Không cần thư viện. Khoảng 30 dòng với `Thumbnailator` + `BufferedImage`.

## 5.4 Bốc ảnh và bốc mẫu

Cả hai dùng chung một `ORDER BY`:

```sql
ORDER BY used_count ASC,
         last_used_at ASC NULLS FIRST,
         RAND()
```

`RAND()` là hàm của H2. Dùng native query, đừng cố diễn đạt bằng JPQL.

Diễn biến với 10 ảnh, bốc 4:

| Lần đăng | Nhóm `used_count` thấp nhất | Kết quả |
|---|---|---|
| 1 | 10 ảnh đều `0` | random 4 |
| 2 | 6 ảnh còn `0` | random 4 trong 6 |
| 3 | 2 ảnh còn `0` | 2 ảnh đó + 2 ảnh cũ nhất |
| 4 | tất cả `1` | vòng lại |

Xoay hết 10 ảnh trong 2–3 bài. Vẫn ngẫu nhiên trong từng nhóm.

**`pool` dùng y nguyên câu trên**, chỉ bỏ các id đã vào `selected`, không `LIMIT`. Nhờ vậy client lấy phần tử đầu pool là đúng luật.

Trường `noRepeatAssetDays` **không dùng để lọc** `WHERE`. Nếu lọc cứng, sản phẩm có 4 ảnh và đăng hằng ngày sẽ trả về 0 ảnh. Nó chỉ dùng để tính `usedRecently` cho viền đỏ ở UI.

## 5.5 Hai hàm phụ

**`String lastPostedLabel(LocalDateTime t)`**

`null` → `"chưa đăng"` · hôm nay → `"hôm nay"` · 1 ngày → `"hôm qua"` · 2–6 ngày → `"N ngày trước"` · ≥7 ngày → `"dd/MM"`

Backend tính, không để client tự so ngày.

**`Readiness readiness(Product p)`**

```
status == HIDDEN                      → HIDDEN
status == DRAFT                       → DRAFT
không có asset enabled                → MISSING_IMAGE
không có template enabled dùng được   → MISSING_TEMPLATE
còn lại                               → READY
```

"template enabled dùng được" = mẫu riêng của sản phẩm **hoặc** mẫu dùng chung (`product_id IS NULL`).

Hàm này quyết định nhãn ở màn A, và quyết định sản phẩm có hiện trong popup hay không.

---

# THỨ TỰ CODE

Làm theo thứ tự này thì mỗi bước đều chạy được và kiểm tra được ngay.

| # | Việc | Kiểm tra bằng |
|---|---|---|
| 1 | 6 entity + repository + `application.yml` | app khởi động, H2 tạo bảng |
| 2 | `renderSpintax` + `fillPlaceholders` + unit test | bảng ca kiểm thử ở 5.1 |
| 3 | A1 health · B2 B3 B1 B4 (CRUD product) · B5 attributes | curl / Postman |
| 4 | B7 B8 B9 B6 (template) · **B10 preview** | B10 trả text đúng |
| 5 | `ImageService` resize + dHash · B11 upload · A4 raw · A5 thumb | mở `/api/assets/1/raw` trên browser |
| 6 | B12 import-folder (nhớ chặn path) · B13 B14 B15 | |
| 7 | **A2 products?status=READY** · `readiness` · `lastPostedLabel` | popup extension hiện danh sách |
| 8 | **A3 drafts** — bốc ảnh, bốc mẫu, sinh variants | popup hiện 4 ảnh + nội dung |
| 9 | **A6 confirm** + chống đếm hai lần + `fill_log` | bấm Điền xong, `used_count` tăng |
| 10 | A7 open-folder (chặn IP) · A8 B19 selectors | |
| 11 | B16 B17 settings · B18 backup | |
| 12 | Trang quản lý HTML tĩnh trong `static/` | |

Bước 7, 8, 9 là lúc extension bắt đầu chạy thật. Trước đó popup sẽ rơi về dữ liệu mẫu và hiện `○ Mất kết nối` — đó là hành vi đúng, không phải lỗi.

---

# BA CÁI BẪY ĐÃ BIẾT

**1. `multipart.max-file-size`** — mặc định Spring chỉ nhận **1MB**. Ảnh điện thoại 5MB. Đã đặt trong `application.yml`, đừng xoá.

**2. CORS phải phủ `/api/assets/{id}/raw`** — không chỉ các endpoint JSON. Extension fetch byte ảnh từ trang `facebook.com`.

**3. H2 chế độ file chỉ cho một process mở.** Chạy JAR hai lần sẽ lỗi file lock. Nếu đã bật service nền thì đừng chạy tay thêm.
