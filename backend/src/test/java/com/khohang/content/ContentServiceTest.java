package com.khohang.content;

import com.khohang.common.exception.SpintaxUnbalancedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Hai cái bẫy về thứ tự Spintax và placeholder — đây là phần dễ sai nhất. */
class ContentServiceTest {

    private final ContentService content =
            new ContentService(new SpintaxParser(), new PlaceholderResolver());

    private static final Map<String, String> ATTRS = Map.of(
            "gia", "45",
            "khu_vuc", "Bình Thạnh");

    @Test
    @DisplayName("BẪY 1: Spintax KHÔNG được ăn mất {{ten}}")
    void spintaxMustNotEatPlaceholders() {
        RenderResult r = content.render("{Mới ra lò|Vừa xong} {{ten}}", null,
                "Cơm gà xối mỡ", ATTRS, new Random(1));

        assertTrue(r.text().contains("Cơm gà xối mỡ"),
                "tên sản phẩm phải còn nguyên, nhận được: " + r.text());
        assertFalse(r.text().contains("{"), r.text());
        assertFalse(r.text().equals("Mới ra lò ten"), "placeholder bị Spintax giải sai");
    }

    @Test
    @DisplayName("BẪY 2: giá trị thuộc tính chứa { } KHÔNG bị Spintax hiểu sai")
    void attributeValueWithBracesSurvives() {
        Map<String, String> attrs = Map.of("khuyen_mai", "mua 2 {tặng 1}");
        RenderResult r = content.render("{{khuyen_mai}}", null, "Cơm gà", attrs, new Random(1));

        assertEquals("mua 2 {tặng 1}", r.text(),
                "giá trị thuộc tính phải giữ nguyên, không bị giải như Spintax");
    }

    @Test
    @DisplayName("Hashtag được nối xuống dòng cuối")
    void hashtagsAppended() {
        RenderResult r = content.render("Cơm gà", "#comnhalam #binhthanh",
                "Cơm gà", ATTRS, new Random(1));
        assertEquals("Cơm gà\n#comnhalam #binhthanh", r.text());
    }

    @Test
    @DisplayName("Hashtag rỗng thì không thêm dòng trống")
    void blankHashtagsIgnored() {
        assertEquals("Cơm gà", content.render("Cơm gà", "   ", "Cơm gà", ATTRS, new Random(1)).text());
        assertEquals("Cơm gà", content.render("Cơm gà", null, "Cơm gà", ATTRS, new Random(1)).text());
    }

    @Test
    @DisplayName("validateTitle chấp nhận {{ten}} nhưng chặn Spintax lệch")
    void validateTitle() {
        assertDoesNotThrow(() -> content.validateTitle("{{ten}} {a|b}"));
        assertDoesNotThrow(() -> content.validateTitle("{{ten}}"));
        assertThrows(SpintaxUnbalancedException.class, () -> content.validateTitle("{a|b {{ten}}"));
    }

    @Test
    @DisplayName("buildVariants sinh nhiều bản khác nhau từ một mẫu")
    void variantsFromSingleTemplate() {
        List<String> out = content.buildVariants(
                List.of(new ContentService.TitleAndTags("{Mới ra lò|Vừa xong|Nóng hổi} {{ten}}", null)),
                "Cơm gà", ATTRS, 3);

        assertTrue(out.size() >= 2, "ít nhất 2 bản khác nhau, nhận được " + out.size());
        assertEquals(out.size(), out.stream().distinct().count(), "không được trùng");
        out.forEach(v -> assertTrue(v.contains("Cơm gà"), v));
    }

    @Test
    @DisplayName("buildVariants dùng hashtag riêng của từng mẫu")
    void variantsUseOwnHashtags() {
        List<String> out = content.buildVariants(List.of(
                new ContentService.TitleAndTags("Mẫu một", "#một"),
                new ContentService.TitleAndTags("Mẫu hai", "#hai")),
                "Cơm gà", ATTRS, 2);

        assertTrue(out.stream().anyMatch(v -> v.contains("#một")), out.toString());
        assertTrue(out.stream().anyMatch(v -> v.contains("#hai")), out.toString());
    }

    @Test
    @DisplayName("Danh sách mẫu rỗng trả về rỗng, không nổ")
    void emptyTemplates() {
        assertTrue(content.buildVariants(List.of(), "Cơm gà", ATTRS, 3).isEmpty());
        assertTrue(content.buildVariants(null, "Cơm gà", ATTRS, 3).isEmpty());
    }
}
