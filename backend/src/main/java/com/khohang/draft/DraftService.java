package com.khohang.draft;

import com.khohang.asset.Asset;
import com.khohang.asset.AssetMapper;
import com.khohang.asset.AssetRepository;
import com.khohang.common.exception.AssetNotInProductException;
import com.khohang.common.exception.NotReadyException;
import com.khohang.content.ContentService;
import com.khohang.filllog.FillLog;
import com.khohang.filllog.FillLogRepository;
import com.khohang.product.Product;
import com.khohang.product.ProductRepository;
import com.khohang.product.ProductService;
import com.khohang.setting.SettingService;
import com.khohang.template.Template;
import com.khohang.template.TemplateRepository;
import com.khohang.template.TemplateService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A3 A6 — hai endpoint quan trọng nhất của toàn hệ thống. */
@Service
@Transactional
public class DraftService {

    /** Cửa sổ chống đếm hai lần. Extension có thể gửi confirm hai lượt cho một lần điền. */
    private static final int DEDUPE_WINDOW_SECONDS = 60;

    private static final int MAX_VARIANTS = 3;

    private final ProductRepository products;
    private final TemplateRepository templates;
    private final AssetRepository assets;
    private final FillLogRepository fillLogs;
    private final ContentService content;
    private final SettingService settings;
    private final ProductService productService;
    private final TemplateService templateService;
    private final AssetMapper assetMapper;

    public DraftService(ProductRepository products, TemplateRepository templates,
                        AssetRepository assets, FillLogRepository fillLogs,
                        ContentService content, SettingService settings,
                        ProductService productService, TemplateService templateService,
                        AssetMapper assetMapper) {
        this.products = products;
        this.templates = templates;
        this.assets = assets;
        this.fillLogs = fillLogs;
        this.content = content;
        this.settings = settings;
        this.productService = productService;
        this.templateService = templateService;
        this.assetMapper = assetMapper;
    }

    // ================= A3 · GET /api/drafts =================

    /**
     * Một request trả đủ mọi thứ popup cần. KHÔNG cập nhật usedCount ở đây —
     * bốc xong người dùng còn sửa, còn đổi, còn có thể huỷ. Việc đếm nằm ở confirm().
     */
    @Transactional(readOnly = true)
    public DraftDtos.DraftResponse build(Long productId, Integer imageCount) {
        Product p = productService.require(productId);

        int target = imageCount != null && imageCount > 0
                ? imageCount
                : settings.defaultImageCount();

        // --- mẫu title ---
        List<Template> picked = templateService.pickUsable(
                productId, settings.noRepeatTemplateDays(), MAX_VARIANTS);

        if (picked.isEmpty()) {
            throw new NotReadyException("Sản phẩm " + productId + " chưa có mẫu title nào dùng được");
        }

        // --- ảnh ---
        List<Asset> selected = assets.pickLeastUsed(productId, target);
        if (selected.isEmpty()) {
            throw new NotReadyException("Sản phẩm " + productId + " chưa có ảnh nào đang bật");
        }

        List<Long> selectedIds = selected.stream().map(Asset::getId).toList();
        // NOT IN () là SQL không hợp lệ — truyền một id không tồn tại khi danh sách rỗng
        List<Asset> pool = assets.poolExcluding(productId,
                selectedIds.isEmpty() ? List.of(-1L) : selectedIds);

        // --- nội dung ---
        Map<String, String> attrs = productService.attributeMap(productId);
        List<ContentService.TitleAndTags> titles = picked.stream()
                .map(t -> new ContentService.TitleAndTags(t.getTitle(), t.getHashtags()))
                .toList();

        List<String> variants = content.buildVariants(titles, p.getName(), attrs, MAX_VARIANTS);

        return new DraftDtos.DraftResponse(
                p.getId(), p.getName(), picked.get(0).getId(), target, variants,
                selected.stream().map(assetMapper::toDraftImage).toList(),
                pool.stream().map(assetMapper::toDraftImage).toList());
    }

    // ================= A6 · POST /api/drafts/confirm =================

    /**
     * Cập nhật cho CẢ BA giá trị result (FILLED, PARTIAL, FALLBACK_COPY).
     * Đếm hơi dư thì ảnh xoay nhanh hơn một chút. Đếm thiếu thì ảnh lặp lại,
     * và khách nhận ra ngay.
     */
    public DraftDtos.ConfirmResponse confirm(DraftDtos.ConfirmRequest req) {
        Product p = productService.require(req.productId());

        // 1. ảnh phải thuộc sản phẩm
        List<Long> ownedIds = assets.findByProductIdOrderBySortOrderAscIdAsc(req.productId())
                .stream().map(Asset::getId).toList();
        for (Long id : req.assetIds()) {
            if (!ownedIds.contains(id)) {
                throw new AssetNotInProductException(id, req.productId());
            }
        }

        // 2. chống đếm hai lần
        String csv = csv(req.assetIds());
        LocalDateTime since = LocalDateTime.now().minusSeconds(DEDUPE_WINDOW_SECONDS);

        Optional<FillLog> recent = fillLogs
                .findFirstByProductIdAndAssetIdsAndResultAndCreatedAtAfter(
                        req.productId(), csv, req.result(), since);

        if (recent.isPresent()) {
            return new DraftDtos.ConfirmResponse(
                    true, recent.get().getId(), 0, false, true, p.getLastPostedAt());
        }

        LocalDateTime now = LocalDateTime.now();

        // 3. đánh dấu đã dùng
        int updatedAssets = assets.markUsed(req.assetIds(), now);

        boolean updatedTemplate = false;
        if (req.templateId() != null) {
            updatedTemplate = templates.markUsed(req.templateId(), now) > 0;
        }

        p.setLastPostedAt(now);
        products.save(p);

        // 4. ghi log
        FillLog logRow = new FillLog();
        logRow.setProductId(req.productId());
        logRow.setTemplateId(req.templateId());
        logRow.setAssetIds(csv);
        logRow.setText(truncate(req.text(), 4000));
        logRow.setResult(req.result());
        fillLogs.save(logRow);

        return new DraftDtos.ConfirmResponse(
                true, logRow.getId(), updatedAssets, updatedTemplate, false, now);
    }

    /** CSV theo ĐÚNG thứ tự nhận được — không sắp lại. */
    private String csv(List<Long> ids) {
        List<String> parts = new ArrayList<>(ids.size());
        for (Long id : ids) {
            parts.add(String.valueOf(id));
        }
        return String.join(",", parts);
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
