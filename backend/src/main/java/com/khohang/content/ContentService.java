package com.khohang.content;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Lõi sinh nội dung. Dùng bởi POST /api/templates/preview và GET /api/drafts.
 *
 * Thứ tự: che placeholder -> Spintax -> trả placeholder về.
 * Nhờ bước che mà cả hai vấn đề đều hết:
 *   - Spintax không ăn mất {{ten}}
 *   - Giá trị thuộc tính chứa { } không bị Spintax hiểu sai
 */
@Service
public class ContentService {

    private final SpintaxParser spintax;
    private final PlaceholderResolver placeholders;

    public ContentService(SpintaxParser spintax, PlaceholderResolver placeholders) {
        this.spintax = spintax;
        this.placeholders = placeholders;
    }

    public RenderResult render(String title, String hashtags,
                               String productName, Map<String, String> attrs) {
        return render(title, hashtags, productName, attrs, new Random());
    }

    public RenderResult render(String title, String hashtags,
                               String productName, Map<String, String> attrs, Random rnd) {

        PlaceholderResolver.Masked masked = placeholders.mask(title == null ? "" : title);
        String spun = spintax.render(masked.text(), rnd);
        RenderResult filled = placeholders.unmask(spun, masked.keys(), productName, attrs);

        String text = filled.text() == null ? "" : filled.text().strip();

        if (hashtags != null && !hashtags.isBlank()) {
            text = text.isEmpty() ? hashtags.strip() : text + "\n" + hashtags.strip();
        }
        return new RenderResult(text, filled.unknownPlaceholders());
    }

    /** Kiểm Spintax trên chuỗi ĐÃ che placeholder. Dùng khi lưu mẫu (B7, B8). */
    public void validateTitle(String title) {
        spintax.validate(placeholders.mask(title == null ? "" : title).text());
    }

    /** Một mẫu title kèm hashtag của chính nó. */
    public record TitleAndTags(String title, String hashtags) {
    }

    /**
     * Sinh 2–4 bản cho GET /api/drafts.
     * Nhiều mẫu -> mỗi mẫu một bản (mỗi mẫu dùng hashtag riêng của nó).
     * Còn thiếu -> render lại mẫu đầu với seed khác nhau.
     * Lọc trùng, giữ nguyên thứ tự.
     */
    public List<String> buildVariants(List<TitleAndTags> templates,
                                      String productName, Map<String, String> attrs,
                                      int max) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (templates == null || templates.isEmpty()) {
            return new ArrayList<>(out);
        }

        for (TitleAndTags t : templates) {
            if (out.size() >= max) {
                break;
            }
            out.add(render(t.title(), t.hashtags(), productName, attrs).text());
        }

        TitleAndTags first = templates.get(0);
        for (int seed = 1; out.size() < max && seed <= max * 6; seed++) {
            out.add(render(first.title(), first.hashtags(), productName, attrs,
                    new Random(seed)).text());
        }
        return new ArrayList<>(out);
    }
}
