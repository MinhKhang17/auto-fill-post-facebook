package com.khohang.product;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * lastPostedLabel không dùng tới dependency nào, nên khởi tạo bằng null là đủ
 * và test chạy rất nhanh (không cần Spring context).
 */
class ProductServiceLabelTest {

    private final ProductService service =
            new ProductService(null, null, null, null, null, null, null, null);

    @Test
    @DisplayName("null -> chưa đăng")
    void never() {
        assertEquals("chưa đăng", service.lastPostedLabel(null));
    }

    @Test
    @DisplayName("Trong ngày -> hôm nay")
    void today() {
        assertEquals("hôm nay", service.lastPostedLabel(LocalDateTime.now().minusHours(2)));
        assertEquals("hôm nay", service.lastPostedLabel(LocalDateTime.now()));
    }

    @Test
    @DisplayName("Một ngày trước -> hôm qua")
    void yesterday() {
        assertEquals("hôm qua", service.lastPostedLabel(
                LocalDateTime.now().minusDays(1).withHour(9)));
    }

    @Test
    @DisplayName("2 đến 6 ngày -> N ngày trước")
    void daysAgo() {
        assertEquals("3 ngày trước", service.lastPostedLabel(
                LocalDateTime.now().minusDays(3).withHour(9)));
        assertEquals("6 ngày trước", service.lastPostedLabel(
                LocalDateTime.now().minusDays(6).withHour(9)));
    }

    @Test
    @DisplayName("Từ 7 ngày -> dd/MM")
    void olderShowsDate() {
        LocalDateTime t = LocalDateTime.now().minusDays(20).withHour(9);
        String expected = String.format("%02d/%02d", t.getDayOfMonth(), t.getMonthValue());
        assertEquals(expected, service.lastPostedLabel(t));
    }
}
