package com.khohang.content;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Thay {{khoa}} bằng giá trị:
 *   {{ten}}  -> tên sản phẩm (đặc biệt, không nằm trong attributes)
 *   còn lại  -> attrs.get(khoa)
 *
 * Không tìm thấy -> thay bằng CHUỖI RỖNG và ghi khoá vào unknownPlaceholders.
 * Để {{gia}} lọt lên bài đăng thật thì rất xấu.
 *
 * CƠ CHẾ CHE: {{khoa}} được thay bằng ký tự điều khiển trước khi chạy Spintax,
 * rồi mới trả lại sau. Hai lý do:
 *   1. Spintax không ăn mất {{khoa}}
 *   2. Giá trị thuộc tính chứa { } không bị Spintax hiểu sai
 *      (ví dụ khuyen_mai = "mua 2 {tặng 1}")
 */
@Component
public class PlaceholderResolver {

    public static final String KEY_PRODUCT_NAME = "ten";
    public static final Pattern KEY_PATTERN = Pattern.compile("^[a-z0-9_]{1,50}$");

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([A-Za-z0-9_]+)}}");
    private static final char MARK_OPEN = '\u0001';
    private static final char MARK_CLOSE = '\u0002';
    private static final Pattern MARKER = Pattern.compile("\u0001(\\d+)\u0002");

    /** Kết quả che: chuỗi đã thay marker, kèm danh sách khoá theo thứ tự xuất hiện. */
    public record Masked(String text, List<String> keys) {
    }

    public Masked mask(String input) {
        if (input == null || input.isEmpty()) {
            return new Masked(input, List.of());
        }
        List<String> keys = new ArrayList<>();
        Matcher m = PLACEHOLDER.matcher(input);
        StringBuilder out = new StringBuilder();

        while (m.find()) {
            int index = keys.size();
            keys.add(m.group(1).toLowerCase());
            m.appendReplacement(out, Matcher.quoteReplacement("" + MARK_OPEN + index + MARK_CLOSE));
        }
        m.appendTail(out);
        return new Masked(out.toString(), keys);
    }

    public RenderResult unmask(String masked, List<String> keys,
                              String productName, Map<String, String> attrs) {
        if (masked == null || masked.isEmpty()) {
            return new RenderResult(masked, List.of());
        }
        LinkedHashSet<String> unknown = new LinkedHashSet<>();
        Matcher m = MARKER.matcher(masked);
        StringBuilder out = new StringBuilder();

        while (m.find()) {
            int index = Integer.parseInt(m.group(1));
            String key = index < keys.size() ? keys.get(index) : null;
            String value = resolve(key, productName, attrs, unknown);
            m.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        m.appendTail(out);

        return new RenderResult(out.toString(), new ArrayList<>(unknown));
    }

    /** Che rồi trả lại ngay, không chạy Spintax. Dùng khi chỉ cần điền placeholder. */
    public RenderResult fill(String input, String productName, Map<String, String> attrs) {
        Masked masked = mask(input);
        return unmask(masked.text(), masked.keys(), productName, attrs);
    }

    private String resolve(String key, String productName,
                           Map<String, String> attrs, LinkedHashSet<String> unknown) {
        if (key == null) {
            return "";
        }
        if (KEY_PRODUCT_NAME.equals(key)) {
            return productName != null ? productName : "";
        }
        String value = attrs != null ? attrs.get(key) : null;
        if (value == null || value.isBlank()) {
            unknown.add(key);
            return "";
        }
        return value;
    }
}
