package com.khohang.content;

import java.util.List;

/**
 * Kết quả render một mẫu title.
 *
 * @param text                 nội dung đã giải Spintax và điền placeholder
 * @param unknownPlaceholders  các {{khoa}} không có trong attributes — đã thay bằng chuỗi rỗng
 */
public record RenderResult(String text, List<String> unknownPlaceholders) {

    public int charCount() {
        return text == null ? 0 : text.length();
    }
}
