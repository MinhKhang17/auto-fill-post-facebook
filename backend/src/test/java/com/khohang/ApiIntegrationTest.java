package com.khohang;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Test xuyên suốt toàn bộ 8 endpoint nhóm A mà extension gọi,
 * cộng các endpoint quản lý cần để dựng được dữ liệu.
 *
 * Mỗi test tự tạo sản phẩm riêng nên không phụ thuộc thứ tự chạy.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiIntegrationTest {

    @Autowired
    private MockMvc mvc;

    // ---------- tiện ích ----------

    /** Ba kiểu ảnh khác nhau rõ rệt để dHash không báo trùng oan. */
    private byte[] png(int kind) throws Exception {
        BufferedImage img = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 400, 300);
            g.setColor(Color.BLACK);
            switch (kind) {
                case 0 -> g.fillRect(0, 0, 200, 300);
                case 1 -> g.fillOval(50, 50, 120, 120);
                default -> {
                    for (int i = 0; i < 400; i += 40) {
                        g.fillRect(i, 0, 20, 300);
                    }
                }
            }
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private long idOf(String json) {
        Matcher m = Pattern.compile("\"id\"\\s*:\\s*(\\d+)").matcher(json);
        assertTrue(m.find(), "không tìm thấy id trong: " + json);
        return Long.parseLong(m.group(1));
    }

    private long createProduct(String name, String status) throws Exception {
        String body = """
                {"name":"%s","type":"FOOD","status":"%s","note":"test"}
                """.formatted(name, status);

        MvcResult res = mvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn();

        return idOf(res.getResponse().getContentAsString());
    }

    private void addTemplate(long productId) throws Exception {
        String body = """
                {"title":"{Mới ra lò|Vừa xong} {{ten}} 🔥\\nGiá {{gia}}k — {{khu_vuc}}",
                 "hashtags":"#comnhalam #binhthanh","enabled":true}
                """;
        mvc.perform(post("/api/products/" + productId + "/templates")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    private void addAttributes(long productId) throws Exception {
        mvc.perform(put("/api/products/" + productId + "/attributes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gia\":\"45\",\"khu_vuc\":\"Bình Thạnh\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gia").value("45"));
    }

    private String uploadThreeImages(long productId) throws Exception {
        MvcResult res = mvc.perform(multipart("/api/products/" + productId + "/assets")
                        .file(new MockMultipartFile("files", "a.png", "image/png", png(0)))
                        .file(new MockMultipartFile("files", "b.png", "image/png", png(1)))
                        .file(new MockMultipartFile("files", "c.png", "image/png", png(2))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.added.length()").value(3))
                .andExpect(jsonPath("$.rejected.length()").value(0))
                .andReturn();
        return res.getResponse().getContentAsString();
    }

    // ================= A1 =================

    @Test
    @DisplayName("A1 · GET /api/health trả UP")
    void health() throws Exception {
        mvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.productCount").exists())
                .andExpect(jsonPath("$.assetCount").exists());
    }

    // ================= Luồng đầy đủ =================

    @Test
    @DisplayName("Luồng đầy đủ: tạo sản phẩm → mẫu → ảnh → draft → confirm → used_count tăng")
    void fullFlow() throws Exception {
        long id = createProduct("Cơm gà xối mỡ", "READY");

        // Chưa có ảnh và mẫu -> không hiện trong danh sách READY
        mvc.perform(get("/api/products").param("status", "READY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + id + ")]").isEmpty());

        addAttributes(id);
        addTemplate(id);
        uploadThreeImages(id);

        // A2 · giờ đã sẵn sàng
        mvc.perform(get("/api/products").param("status", "READY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + id + ")].readiness").value("READY"))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].enabledAssetCount").value(3));

        // A3 · draft
        MvcResult draftRes = mvc.perform(get("/api/drafts").param("productId", String.valueOf(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(id))
                .andExpect(jsonPath("$.imageTarget").value(4))
                .andExpect(jsonPath("$.templateId").isNumber())
                // chỉ có 3 ảnh nên selected = 3, pool rỗng
                .andExpect(jsonPath("$.selected.length()").value(3))
                .andExpect(jsonPath("$.pool.length()").value(0))
                .andExpect(jsonPath("$.variants.length()").value(org.hamcrest.Matchers.greaterThan(0)))
                // từng ảnh phải có đủ field extension cần
                .andExpect(jsonPath("$.selected[0].rawUrl").exists())
                .andExpect(jsonPath("$.selected[0].thumbUrl").exists())
                .andExpect(jsonPath("$.selected[0].fileName").exists())
                .andReturn();

        String draft = draftRes.getResponse().getContentAsString();

        // Nội dung đã render: có giá trị thuộc tính, không còn placeholder hay Spintax
        assertTrue(draft.contains("45"), "thiếu giá tiền trong variants: " + draft);
        assertTrue(draft.contains("Bình Thạnh"), "thiếu khu vực: " + draft);
        assertFalse(draft.contains("{{"), "placeholder lọt ra ngoài: " + draft);

        // A4 A5 · ảnh
        Matcher m = Pattern.compile("\"rawUrl\"\\s*:\\s*\"/api/assets/(\\d+)/raw\"").matcher(draft);
        assertTrue(m.find());
        long assetId = Long.parseLong(m.group(1));

        mvc.perform(get("/api/assets/" + assetId + "/raw"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"));

        mvc.perform(get("/api/assets/" + assetId + "/thumb").param("w", "200"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"));

        // Lấy đủ 3 id ảnh theo thứ tự trong selected
        Matcher all = Pattern.compile("/api/assets/(\\d+)/raw").matcher(draft);
        StringBuilder ids = new StringBuilder();
        int n = 0;
        while (all.find() && n < 3) {
            if (n > 0) {
                ids.append(",");
            }
            ids.append(all.group(1));
            n++;
        }

        Matcher tm = Pattern.compile("\"templateId\"\\s*:\\s*(\\d+)").matcher(draft);
        assertTrue(tm.find());
        String templateId = tm.group(1);

        String confirmBody = """
                {"productId":%d,"templateId":%s,"assetIds":[%s],
                 "text":"nội dung đã điền","result":"FILLED"}
                """.formatted(id, templateId, ids);

        // A6 · confirm
        mvc.perform(post("/api/drafts/confirm")
                        .contentType(MediaType.APPLICATION_JSON).content(confirmBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.updatedAssets").value(3))
                .andExpect(jsonPath("$.updatedTemplate").value(true))
                .andExpect(jsonPath("$.duplicateIgnored").value(false))
                .andExpect(jsonPath("$.productLastPostedAt").exists());

        // used_count đã tăng
        mvc.perform(get("/api/products/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assets[0].usedCount").value(1))
                .andExpect(jsonPath("$.assets[0].usedRecently").value(true))
                .andExpect(jsonPath("$.templates[0].usedCount").value(1));

        // Gửi lại y nguyên trong 60 giây -> bỏ qua, không đếm hai lần
        mvc.perform(post("/api/drafts/confirm")
                        .contentType(MediaType.APPLICATION_JSON).content(confirmBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicateIgnored").value(true))
                .andExpect(jsonPath("$.updatedAssets").value(0));

        mvc.perform(get("/api/products/" + id))
                .andExpect(jsonPath("$.assets[0].usedCount").value(1));
    }

    // ================= Chống trùng ảnh =================

    @Test
    @DisplayName("Upload lại cùng một ảnh -> vào nhóm duplicates, không lưu thêm")
    void duplicateImageRejected() throws Exception {
        long id = createProduct("Bún thịt nướng", "READY");

        mvc.perform(multipart("/api/products/" + id + "/assets")
                        .file(new MockMultipartFile("files", "x.png", "image/png", png(0))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.added.length()").value(1));

        mvc.perform(multipart("/api/products/" + id + "/assets")
                        .file(new MockMultipartFile("files", "x-copy.png", "image/png", png(0))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.added.length()").value(0))
                .andExpect(jsonPath("$.duplicates.length()").value(1))
                .andExpect(jsonPath("$.duplicates[0].existingAssetId").isNumber());
    }

    @Test
    @DisplayName("Tệp không phải ảnh -> vào nhóm rejected, không nổ 500")
    void nonImageRejected() throws Exception {
        long id = createProduct("Thử tệp lạ", "DRAFT");

        mvc.perform(multipart("/api/products/" + id + "/assets")
                        .file(new MockMultipartFile("files", "ghi-chu.txt", "text/plain",
                                "đây không phải ảnh".getBytes())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rejected.length()").value(1))
                .andExpect(jsonPath("$.added.length()").value(0));
    }

    // ================= Lỗi =================

    @Test
    @DisplayName("Spintax lệch dấu -> 400 SPINTAX_UNBALANCED")
    void spintaxUnbalanced() throws Exception {
        long id = createProduct("Mẫu lỗi", "DRAFT");

        mvc.perform(post("/api/products/" + id + "/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"{Mới ra lò|Vừa xong {{ten}}\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("SPINTAX_UNBALANCED"))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("Khoá thuộc tính có dấu cách -> 400 VALIDATION_FAILED kèm fields")
    void badAttributeKey() throws Exception {
        long id = createProduct("Khoá sai", "DRAFT");

        mvc.perform(put("/api/products/" + id + "/attributes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"Khu Vuc\":\"Bình Thạnh\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields['Khu Vuc']").exists());
    }

    @Test
    @DisplayName("Thiếu name -> 400 VALIDATION_FAILED từ @Valid")
    void beanValidation() throws Exception {
        mvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"FOOD\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.name").exists());
    }

    @Test
    @DisplayName("Draft trên sản phẩm chưa có ảnh -> 400 NOT_READY")
    void draftNotReady() throws Exception {
        long id = createProduct("Chưa có gì", "READY");
        addTemplate(id);

        mvc.perform(get("/api/drafts").param("productId", String.valueOf(id)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("NOT_READY"));
    }

    @Test
    @DisplayName("Sản phẩm không tồn tại -> 404 NOT_FOUND")
    void notFound() throws Exception {
        mvc.perform(get("/api/products/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("confirm với ảnh của sản phẩm khác -> 400 ASSET_NOT_IN_PRODUCT")
    void assetNotInProduct() throws Exception {
        long a = createProduct("Sản phẩm A", "READY");
        long b = createProduct("Sản phẩm B", "READY");
        addTemplate(a);
        String uploaded = uploadThreeImages(a);
        long assetOfA = idOf(uploaded);

        mvc.perform(post("/api/drafts/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"assetIds":[%d],"result":"FILLED"}
                                """.formatted(b, assetOfA)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("ASSET_NOT_IN_PRODUCT"));
    }

    @Test
    @DisplayName("import-folder ngoài gốc cho phép -> 400 PATH_NOT_ALLOWED")
    void importPathBlocked() throws Exception {
        long id = createProduct("Thử path", "DRAFT");

        mvc.perform(post("/api/assets/import-folder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":%d,\"path\":\"/etc\"}".formatted(id)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("PATH_NOT_ALLOWED"));
    }

    // ================= A8 B10 B16 B17 =================

    @Test
    @DisplayName("A8 · GET /api/selectors trả {} rồi lưu và đọc lại được")
    void selectors() throws Exception {
        mvc.perform(get("/api/selectors"))
                .andExpect(status().isOk());

        mvc.perform(put("/api/selectors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"textbox":"[role=\\"textbox\\"]",
                                 "composerTriggerText":["bạn đang nghĩ gì","create post"]}
                                """))
                .andExpect(status().isOk());

        mvc.perform(get("/api/selectors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.textbox").value("[role=\"textbox\"]"))
                .andExpect(jsonPath("$.composerTriggerText.length()").value(2))
                .andExpect(jsonPath("$.composerTriggerText[0]").value("bạn đang nghĩ gì"));
    }

    @Test
    @DisplayName("B10 · preview render được title đang gõ và báo placeholder thiếu")
    void preview() throws Exception {
        long id = createProduct("Xem trước", "DRAFT");
        addAttributes(id);

        mvc.perform(post("/api/templates/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,
                                 "title":"{Mới|Vừa} {{ten}} giá {{gia}}k {{khuyen_mai}}",
                                 "hashtags":"#test"}
                                """.formatted(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").exists())
                .andExpect(jsonPath("$.charCount").isNumber())
                .andExpect(jsonPath("$.unknownPlaceholders[0]").value("khuyen_mai"));
    }

    @Test
    @DisplayName("B16 B17 · settings đọc được và validate khoảng giá trị")
    void settings() throws Exception {
        mvc.perform(get("/api/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultImageCount").value(4))
                .andExpect(jsonPath("$.imageRoot").exists())
                .andExpect(jsonPath("$.stats.productCount").isNumber());

        mvc.perform(put("/api/settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jpegQuality\":10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.jpegQuality").exists());

        mvc.perform(put("/api/settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"noRepeatAssetDays\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.noRepeatAssetDays").value(10));
    }

    @Test
    @DisplayName("A7 · open-folder trả ok=false kèm path khi máy không có desktop")
    void openFolder() throws Exception {
        long id = createProduct("Mở folder", "DRAFT");

        mvc.perform(post("/api/assets/open-folder").param("productId", String.valueOf(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.path").exists())
                .andExpect(jsonPath("$.ok").exists());
    }

    @Test
    @DisplayName("B14 · reorder gán lại sortOrder theo đúng thứ tự gửi lên")
    void reorder() throws Exception {
        long id = createProduct("Sắp thứ tự", "READY");
        String uploaded = uploadThreeImages(id);

        Matcher m = Pattern.compile("\"id\"\\s*:\\s*(\\d+)").matcher(uploaded);
        assertTrue(m.find());
        long first = Long.parseLong(m.group(1));
        assertTrue(m.find());
        long second = Long.parseLong(m.group(1));
        assertTrue(m.find());
        long third = Long.parseLong(m.group(1));

        mvc.perform(put("/api/products/" + id + "/assets/order")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assetIds\":[%d,%d,%d]}".formatted(third, first, second)))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/products/" + id))
                .andExpect(jsonPath("$.assets[0].id").value(third))
                .andExpect(jsonPath("$.assets[1].id").value(first))
                .andExpect(jsonPath("$.assets[2].id").value(second));
    }
}
