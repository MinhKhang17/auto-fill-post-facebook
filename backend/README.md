# Kho Hàng FB — Backend

Spring Boot 4.1.0 · Java 21 · H2 file · 27 endpoint đã cài đặt đầy đủ

```
backend/
├── pom.xml              Maven, 7 dependency, có JaCoCo
├── Dockerfile           build 2 tầng, JRE headless + font cho watermark
├── docker-compose.yml   volume, restart unless-stopped, biến môi trường
├── DOCKER.md            cách chạy trên Ubuntu server
├── API_CONTRACT.md      đặc tả 27 endpoint: request, response, mã lỗi
├── README.md            file này
└── src/
    ├── main/java/com/khohang/   58 file
    ├── main/resources/          application.yml
    ├── test/java/com/khohang/   6 file, 53 test case
    └── test/resources/          application-test.yml
```

---

## Chạy

### Trên máy có Java

```bash
mvn -B test          # 53 test + báo cáo độ phủ
mvn -B spring-boot:run
```

### Trên Ubuntu server bằng Docker

```bash
mkdir -p data images backup import
docker compose up -d --build
curl http://localhost:8080/api/health
```

Chi tiết, kèm cách mở cho mạng LAN và ba điểm khác biệt khi chạy trong container:
xem `DOCKER.md`.

---

## Trạng thái: đã xong, CHƯA biên dịch thử

**Tôi không build được ở môi trường của mình** — proxy chặn `repo.maven.apache.org`
(trả 403: *no rule or network setting allows this host*). Nên lệnh đầu tiên bạn
chạy phải là `mvn -B test`.

Những gì tôi kiểm tra được mà không cần mạng, trên 64 file:

* `package` khớp đường dẫn thư mục
* Tên type khớp tên file
* Ngoặc nhọn cân bằng (đã bỏ chuỗi, text block và comment trước khi đếm)
* Mọi `import com.khohang.*` trỏ tới type có thật
* Không còn `UnsupportedOperationException` stub, không còn `TODO`
* `pom.xml` hợp lệ XML; 3 file YAML hợp lệ
* Đối chiếu từng endpoint và từng tên field JSON với extension (xem mục dưới)

Việc này bắt được lỗi sai package và import chéo, **không thay được trình biên dịch**.

### Hai chỗ tôi chủ động tránh rủi ro

**Không chạm tới lớp nào của Jackson.** Spring Boot 4 dùng Jackson 3 và đã đổi
namespace package. Nên:

* `ApiError` không có `@JsonInclude` — JSON lỗi sẽ có `"fields": null` khi không
  phải lỗi validation. Vô hại với mọi client.
* Selector Facebook lưu mỗi khoá một dòng trong bảng `setting` với tiền tố
  `fbsel.`, không lưu dạng chuỗi JSON. Spring tự chuyển `Map` sang JSON.

Kết quả: thư viện ngoài duy nhất mà code `import` là **Lombok** và **Thumbnailator**.

**pom ghim 4.1.0.** Bản này ra 10/06/2026, nhiều nguồn xác nhận GA. Bản 4.2.0 có
dấu hiệu đã ra nhưng tôi không xác nhận được qua Maven Central. Lên 4.2.0 chỉ là
đổi một dòng.

---

## Test và độ phủ

```bash
mvn -B test
# báo cáo: target/site/jacoco/index.html
```

**53 test case trong 6 file:**

| File | Số test | Nội dung |
|---|---|---|
| `SpintaxParserTest` | 10 | đúng bảng ca kiểm thử ở mục 5.1 của hợp đồng, gồm lồng nhau, nhánh rỗng, lệch ngoặc |
| `PlaceholderResolverTest` | 8 | `{{ten}}`, giá trị rỗng, khoá thiếu báo một lần, `KEY_PATTERN` |
| `ContentServiceTest` | 8 | **hai cái bẫy về thứ tự**, hashtag, `buildVariants` |
| `PerceptualHashTest` | 6 | cùng ảnh khác kích thước vẫn trùng, ảnh khác thì không, hex đi về |
| `ProductServiceLabelTest` | 5 | `lastPostedLabel` đủ 5 nhánh |
| `ApiIntegrationTest` | 16 | MockMvc xuyên suốt, H2 trong RAM |

Hai test tôi coi là quan trọng nhất, trong `ContentServiceTest`:

```java
// BẪY 1: Spintax không được ăn mất {{ten}}
render("{Mới ra lò|Vừa xong} {{ten}}") phải còn "Cơm gà xối mỡ"

// BẪY 2: giá trị thuộc tính chứa { } không bị Spintax hiểu sai
khuyen_mai = "mua 2 {tặng 1}"  ->  phải giữ nguyên
```

Hai yêu cầu này xung đột nếu làm ngây thơ. Giải pháp: che `{{khoa}}` bằng ký tự
điều khiển trước khi chạy Spintax, rồi trả lại sau. Xem `PlaceholderResolver.mask`.

`ApiIntegrationTest` chạy trọn luồng thật: tạo sản phẩm → thuộc tính → mẫu title →
upload 3 ảnh PNG sinh trong test → `GET /api/drafts` → `POST /api/drafts/confirm`
→ kiểm `used_count` đã tăng → gửi lại y nguyên và kiểm `duplicateIgnored`.

JaCoCo loại `*Dtos*`, `config/` và class `Application` khỏi phép tính, vì chúng chỉ
có getter nên tính vào sẽ làm con số đẹp giả.

---

## Đối chiếu với extension

Tôi trích mọi endpoint và mọi tên field JSON mà `popup.js`, `background.js`,
`content.js` thực sự đọc, rồi so với DTO của backend.

**Khớp hết:**

| Extension đọc | Backend trả |
|---|---|
| `item.id` `item.name` `item.assetCount` `item.thumbUrl` `item.lastPostedLabel` | `ProductDtos.ListItem` ✓ |
| `d.templateId` `d.imageTarget` `d.variants` `d.selected` `d.pool` | `DraftDtos.DraftResponse` ✓ |
| `img.id` `img.rawUrl` `img.thumbUrl` `img.fileName` | `DraftDtos.DraftImage` ✓ |
| gửi `productId` `templateId` `assetIds` `text` `result` | `DraftDtos.ConfirmRequest` ✓ |

**Một lỗi thật tìm được, đã sửa:** `content.js` đọc `payload.selectors` nhưng
**không nơi nào gán nó**. Nghĩa là `GET /api/selectors` là endpoint chết, và tính
năng "sửa selector khi Facebook đổi DOM, không cần build lại extension" không
hoạt động. Đã sửa `background.js` để nạp `/api/selectors`, cache trong phiên, và
gắn vào payload trước khi gửi sang content script.

**Một chỗ nữa đã sửa:** `popup.js` lấy `maxImageCount` và `warnImageCount` từ
`config.js`, nên giá trị bạn đặt trong màn Cài đặt không có hiệu lực. Giờ popup
gọi `GET /api/settings` khi mở và ưu tiên giá trị từ server, `config.js` chỉ còn
là dự phòng khi offline.

**Một chỗ để nguyên có chủ ý:** `ENDPOINTS.HEALTH` khai báo mà popup không gọi.
Popup suy ra trạng thái kết nối từ việc `GET /api/products` thành công hay không —
đỡ một request. `/api/health` vẫn hữu ích để `curl` kiểm tra.

---

## Ba hành vi dễ tưởng là lỗi

**`POST /api/assets/open-folder` trả `ok: false` trong Docker.**
Container không có desktop nên `Desktop.getDesktop()` không dùng được. Response vẫn
trả `path` để popup hiện đường dẫn. Đây là thiết kế.

**`noRepeatAssetDays` không có trong câu `WHERE`.**
Nếu lọc cứng, sản phẩm có 4 ảnh mà đăng hằng ngày sẽ trả về 0 ảnh. Nó chỉ dùng để
tính `usedRecently` cho viền đỏ ở UI. Việc tránh lặp nằm ở `ORDER BY used_count ASC`.

**`confirm` tăng `used_count` cho cả `FALLBACK_COPY`.**
Đếm hơi dư thì ảnh xoay nhanh hơn một chút. Đếm thiếu thì ảnh lặp lại và khách
nhận ra ngay.

---

## Nếu `mvn test` báo lỗi

Ba chỗ tôi nghi nhất, theo thứ tự:

1. **Spring Boot 4.1.0 không resolve được** → đổi sang `4.2.0` hoặc bản 4.x hiện có.
2. **Lombok** `@Getter`/`@Setter` trên 6 entity. Lỗi thì bỏ Lombok khỏi `pom.xml`
   và tự viết accessor — không chỗ nào khác dùng Lombok.
3. **`RAND()` và `NULLS FIRST`** trong hai native query ở `AssetRepository`. Cả hai
   đều là cú pháp H2 chuẩn, nhưng nếu đổi sang PostgreSQL thì `RAND()` phải thành
   `RANDOM()`.

Gửi tôi output lỗi, tôi sửa.
