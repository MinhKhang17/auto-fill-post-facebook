package com.khohang.content;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlaceholderResolverTest {

    private final PlaceholderResolver resolver = new PlaceholderResolver();

    private static final Map<String, String> ATTRS = Map.of(
            "gia", "45",
            "khu_vuc", "Bình Thạnh");

    @Test
    @DisplayName("{{ten}} lấy tên sản phẩm, không lấy từ attributes")
    void productName() {
        RenderResult r = resolver.fill("{{ten}} nóng hổi", "Cơm gà", ATTRS);
        assertEquals("Cơm gà nóng hổi", r.text());
        assertTrue(r.unknownPlaceholders().isEmpty());
    }

    @Test
    @DisplayName("Khoá có trong attributes thì điền giá trị")
    void fromAttributes() {
        RenderResult r = resolver.fill("Giá {{gia}}k — {{khu_vuc}}", "Cơm gà", ATTRS);
        assertEquals("Giá 45k — Bình Thạnh", r.text());
    }

    @Test
    @DisplayName("Khoá không có -> thay CHUỖI RỖNG và báo vào unknownPlaceholders")
    void unknownBecomesEmpty() {
        RenderResult r = resolver.fill("Giá {{gia}}k {{khuyen_mai}}", "Cơm gà", ATTRS);
        assertEquals("Giá 45k", r.text().strip());
        assertEquals(List.of("khuyen_mai"), r.unknownPlaceholders());
        assertFalse(r.text().contains("{{"), "không được để {{...}} lọt ra ngoài");
    }

    @Test
    @DisplayName("Giá trị rỗng cũng tính là không có")
    void blankValueIsUnknown() {
        RenderResult r = resolver.fill("{{gia}}", "Cơm gà", Map.of("gia", "  "));
        assertEquals("", r.text());
        assertEquals(List.of("gia"), r.unknownPlaceholders());
    }

    @Test
    @DisplayName("Mỗi khoá thiếu chỉ báo một lần dù xuất hiện nhiều lần")
    void unknownReportedOnce() {
        RenderResult r = resolver.fill("{{x}} {{x}} {{x}}", "Cơm gà", Map.of());
        assertEquals(List.of("x"), r.unknownPlaceholders());
    }

    @Test
    @DisplayName("mask thay placeholder bằng marker và nhớ đúng thứ tự khoá")
    void maskKeepsOrder() {
        PlaceholderResolver.Masked m = resolver.mask("{{ten}} {{gia}} {{ten}}");
        assertEquals(List.of("ten", "gia", "ten"), m.keys());
        assertFalse(m.text().contains("{{"));
        assertFalse(m.text().contains("}}"));
    }

    @Test
    @DisplayName("Khoá viết hoa được chuẩn hoá về chữ thường")
    void keyLowercased() {
        RenderResult r = resolver.fill("{{GIA}}", "Cơm gà", ATTRS);
        assertEquals("45", r.text());
    }

    @Test
    @DisplayName("KEY_PATTERN chặn khoá có dấu cách hoặc chữ hoa")
    void keyPattern() {
        assertTrue(PlaceholderResolver.KEY_PATTERN.matcher("khu_vuc").matches());
        assertTrue(PlaceholderResolver.KEY_PATTERN.matcher("gia2").matches());
        assertFalse(PlaceholderResolver.KEY_PATTERN.matcher("Khu Vuc").matches());
        assertFalse(PlaceholderResolver.KEY_PATTERN.matcher("khu-vuc").matches());
        assertFalse(PlaceholderResolver.KEY_PATTERN.matcher("").matches());
    }
}
