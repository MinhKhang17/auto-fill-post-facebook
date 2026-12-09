package com.khohang.content;

import com.khohang.common.exception.SpintaxUnbalancedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Bảng ca kiểm thử lấy từ API_CONTRACT.md mục 5.1. */
class SpintaxParserTest {

    private final SpintaxParser parser = new SpintaxParser();

    @Test
    @DisplayName("{a|b} ra a hoặc b, và cả hai đều xuất hiện khi chạy nhiều lần")
    void twoBranches() {
        Set<String> seen = new HashSet<>();
        // Một Random dùng chung: new Random(i) với seed liên tiếp cho nextInt(2) đầu tiên gần như luôn cùng giá trị
        Random rnd = new Random(42);
        for (int i = 0; i < 200; i++) {
            String out = parser.render("{a|b}", rnd);
            assertTrue(out.equals("a") || out.equals("b"), "ra ngoài tập mong đợi: " + out);
            seen.add(out);
        }
        assertEquals(Set.of("a", "b"), seen, "phải bốc được cả hai nhánh");
    }

    @Test
    @DisplayName("{a|{b|c}} lồng nhau ra a, b hoặc c")
    void nested() {
        Set<String> seen = new HashSet<>();
        // Một Random dùng chung: new Random(i) với seed liên tiếp cho nextInt(2) đầu tiên gần như luôn cùng giá trị
        Random rnd = new Random(42);
        for (int i = 0; i < 400; i++) {
            String out = parser.render("{a|{b|c}}", rnd);
            assertTrue(Set.of("a", "b", "c").contains(out), "ra ngoài tập mong đợi: " + out);
            seen.add(out);
        }
        assertEquals(Set.of("a", "b", "c"), seen);
    }

    @Test
    @DisplayName("x{|y} — nhánh rỗng là hợp lệ, ra x hoặc xy")
    void emptyBranch() {
        Set<String> seen = new HashSet<>();
        // Một Random dùng chung: new Random(i) với seed liên tiếp cho nextInt(2) đầu tiên gần như luôn cùng giá trị
        Random rnd = new Random(42);
        for (int i = 0; i < 200; i++) {
            seen.add(parser.render("x{|y}", rnd));
        }
        assertEquals(Set.of("x", "xy"), seen);
    }

    @Test
    @DisplayName("{a} một nhánh ra a")
    void singleBranch() {
        assertEquals("a", parser.render("{a}", new Random(1)));
    }

    @Test
    @DisplayName("Không có ngoặc thì giữ nguyên")
    void noBraces() {
        String in = "Cơm gà xối mỡ 45k — Bình Thạnh";
        assertEquals(in, parser.render(in, new Random(1)));
    }

    @Test
    @DisplayName("{a|b thiếu dấu đóng -> SpintaxUnbalancedException")
    void unbalancedMissingClose() {
        assertThrows(SpintaxUnbalancedException.class, () -> parser.render("{a|b", new Random(1)));
    }

    @Test
    @DisplayName("a}b thừa dấu đóng -> SpintaxUnbalancedException kèm vị trí")
    void unbalancedExtraClose() {
        SpintaxUnbalancedException ex = assertThrows(SpintaxUnbalancedException.class,
                () -> parser.render("a}b", new Random(1)));
        assertEquals(1, ex.position());
    }

    @Test
    @DisplayName("null và chuỗi rỗng không nổ")
    void nullSafe() {
        assertNull(parser.render(null, new Random(1)));
        assertEquals("", parser.render("", new Random(1)));
    }

    @Test
    @DisplayName("Nhiều cặp trong một câu đều được giải")
    void multiplePairs() {
        String out = parser.render("{Mới|Vừa} ra lò {hôm nay|sáng nay}", new Random(7));
        assertFalse(out.contains("{"), out);
        assertFalse(out.contains("|"), out);
        assertTrue(out.contains("ra lò"));
    }

    @Test
    @DisplayName("validate không ném khi cân bằng")
    void validateOk() {
        assertDoesNotThrow(() -> parser.validate("{a|{b|c}} xong {d}"));
    }
}
