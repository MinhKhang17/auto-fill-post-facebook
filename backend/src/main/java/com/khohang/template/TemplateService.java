package com.khohang.template;

import com.khohang.common.exception.NotFoundException;
import com.khohang.content.ContentService;
import com.khohang.content.RenderResult;
import com.khohang.product.Product;
import com.khohang.product.ProductService;
import com.khohang.setting.SettingService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional
public class TemplateService {

    private final TemplateRepository templates;
    private final TemplateMapper mapper;
    private final ContentService content;
    private final ProductService productService;
    private final SettingService settings;

    public TemplateService(TemplateRepository templates, TemplateMapper mapper,
                           ContentService content, ProductService productService,
                           SettingService settings) {
        this.templates = templates;
        this.mapper = mapper;
        this.content = content;
        this.productService = productService;
        this.settings = settings;
    }

    // ================= B6 =================

    @Transactional(readOnly = true)
    public List<TemplateDtos.Item> listShared() {
        return templates.findByProductIdIsNullOrderByIdAsc().stream().map(mapper::toItem).toList();
    }

    // ================= B7 B8 B9 =================

    /** productId null = mẫu dùng chung. Spintax lệch dấu -> SpintaxUnbalancedException. */
    public TemplateDtos.Item create(Long productId, TemplateDtos.SaveRequest req) {
        if (productId != null) {
            productService.require(productId);
        }
        content.validateTitle(req.title());

        Template t = new Template();
        t.setProductId(productId);
        apply(t, req);
        templates.save(t);
        return mapper.toItem(t);
    }

    public TemplateDtos.Item update(Long id, TemplateDtos.SaveRequest req) {
        Template t = require(id);
        content.validateTitle(req.title());
        apply(t, req);
        templates.save(t);
        return mapper.toItem(t);
    }

    private void apply(Template t, TemplateDtos.SaveRequest req) {
        t.setTitle(req.title());
        t.setHashtags(req.hashtags());
        t.setEnabled(req.enabled() == null || req.enabled());
    }

    public void delete(Long id) {
        require(id);
        templates.deleteById(id);
    }

    // ================= B10 · xem trước =================

    /** Nhận title ĐANG GÕ trong ô, chưa lưu. Không nhận templateId. */
    @Transactional(readOnly = true)
    public TemplateDtos.PreviewResponse preview(TemplateDtos.PreviewRequest req) {
        Product p = productService.require(req.productId());
        content.validateTitle(req.title());

        RenderResult r = content.render(req.title(), req.hashtags(),
                p.getName(), productService.attributeMap(p.getId()));

        return new TemplateDtos.PreviewResponse(r.text(), r.charCount(), r.unknownPlaceholders());
    }

    // ================= bốc mẫu cho draft =================

    /**
     * Chọn mẫu chưa dùng trong noRepeatDays ngày, ưu tiên usedCount thấp nhất.
     * Nếu lọc cứng mà hết mẫu thì quay lại danh sách đầy đủ — thà lặp mẫu
     * còn hơn không có nội dung nào.
     */
    @Transactional(readOnly = true)
    public List<Template> pickUsable(Long productId, int noRepeatDays, int max) {
        List<Template> all = templates.findUsableForProduct(productId);
        if (all.isEmpty()) {
            return all;
        }

        LocalDateTime cutoff = LocalDateTime.now().minusDays(noRepeatDays);
        List<Template> fresh = all.stream()
                .filter(t -> t.getLastUsedAt() == null || t.getLastUsedAt().isBefore(cutoff))
                .toList();

        List<Template> source = fresh.isEmpty() ? all : fresh;
        return source.size() <= max ? source : source.subList(0, max);
    }

    @Transactional(readOnly = true)
    public Template require(Long id) {
        return templates.findById(id).orElseThrow(() -> NotFoundException.of("Mẫu title", id));
    }
}
