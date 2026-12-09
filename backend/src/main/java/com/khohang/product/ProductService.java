package com.khohang.product;

import com.khohang.asset.Asset;
import com.khohang.asset.AssetMapper;
import com.khohang.asset.AssetRepository;
import com.khohang.common.ErrorCode;
import com.khohang.common.exception.AppException;
import com.khohang.common.exception.NotFoundException;
import com.khohang.common.exception.ValidationFailedException;
import com.khohang.content.PlaceholderResolver;
import com.khohang.setting.SettingService;
import com.khohang.template.Template;
import com.khohang.template.TemplateMapper;
import com.khohang.template.TemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class ProductService {

    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("dd/MM");

    private final ProductRepository products;
    private final ProductAttributeRepository attributes;
    private final TemplateRepository templates;
    private final AssetRepository assets;
    private final AssetMapper assetMapper;
    private final TemplateMapper templateMapper;
    private final SettingService settings;
    private final com.khohang.config.AppProperties props;

    public ProductService(ProductRepository products,
                          ProductAttributeRepository attributes,
                          TemplateRepository templates,
                          AssetRepository assets,
                          AssetMapper assetMapper,
                          TemplateMapper templateMapper,
                          SettingService settings,
                          com.khohang.config.AppProperties props) {
        this.products = products;
        this.attributes = attributes;
        this.templates = templates;
        this.assets = assets;
        this.assetMapper = assetMapper;
        this.templateMapper = templateMapper;
        this.settings = settings;
        this.props = props;
    }

    // ================= A2 · GET /api/products =================

    /**
     * Khi status=READY thì chỉ trả sản phẩm VỪA có status READY VỪA qua readiness check.
     * Popup gọi đúng cách này, nên nó không bao giờ thấy sản phẩm thiếu ảnh.
     */
    @Transactional(readOnly = true)
    public List<ProductDtos.ListItem> list(ProductStatus status, ProductType type, String q) {
        String query = (q == null || q.isBlank()) ? null : q.strip();

        List<ProductDtos.ListItem> out = new ArrayList<>();
        for (Product p : products.search(status, type, query)) {
            Readiness readiness = readiness(p);

            if (status == ProductStatus.READY && readiness != Readiness.READY) {
                continue;
            }

            long assetCount = assets.countByProductId(p.getId());
            long enabledAssets = assets.countByProductIdAndEnabledTrue(p.getId());
            long templateCount = templates.countByProductIdAndEnabledTrue(p.getId());

            String thumbUrl = assets
                    .findFirstByProductIdAndEnabledTrueOrderBySortOrderAscIdAsc(p.getId())
                    .map(a -> AssetMapper.thumbUrl(a.getId()))
                    .orElse(null);

            out.add(new ProductDtos.ListItem(
                    p.getId(), p.getName(), p.getType(), p.getStatus(), readiness,
                    thumbUrl, assetCount, enabledAssets, templateCount,
                    p.getLastPostedAt(), lastPostedLabel(p.getLastPostedAt())));
        }
        return out;
    }

    // ================= B1 · GET /api/products/{id} =================

    @Transactional(readOnly = true)
    public ProductDtos.Detail get(Long id) {
        Product p = require(id);
        int noRepeat = settings.noRepeatAssetDays();

        List<com.khohang.template.TemplateDtos.Item> templateItems =
                templates.findUsableForProduct(id).stream().map(templateMapper::toItem).toList();

        List<com.khohang.asset.AssetDtos.Item> assetItems =
                assets.findByProductIdOrderBySortOrderAscIdAsc(id).stream()
                        .map(a -> assetMapper.toItem(a, noRepeat)).toList();

        return new ProductDtos.Detail(
                p.getId(), p.getName(), p.getType(), p.getStatus(), readiness(p),
                p.getNote(), p.getLastPostedAt(), p.getCreatedAt(), p.getUpdatedAt(),
                attributeMap(id), templateItems, assetItems);
    }

    // ================= B2 B3 · tạo và sửa =================

    public ProductDtos.Detail create(ProductDtos.SaveRequest req) {
        Product p = new Product();
        apply(p, req);
        products.save(p);
        return get(p.getId());
    }

    public ProductDtos.Detail update(Long id, ProductDtos.SaveRequest req) {
        Product p = require(id);
        apply(p, req);
        products.save(p);
        return get(id);
    }

    private void apply(Product p, ProductDtos.SaveRequest req) {
        p.setName(req.name().strip());
        p.setType(req.type());
        p.setStatus(req.status() != null ? req.status() : ProductStatus.DRAFT);
        p.setNote(req.note());
    }

    // ================= B4 · xoá =================

    /** File ảnh chuyển sang app.deleted-dir, KHÔNG xoá hẳn. Xoá nhầm thì lấy lại được. */
    public void delete(Long id) {
        require(id);

        List<Asset> list = assets.findByProductIdOrderBySortOrderAscIdAsc(id);
        for (Asset a : list) {
            moveToDeleted(a);
        }

        assets.deleteByProductId(id);
        templates.deleteByProductId(id);
        attributes.deleteByProductId(id);
        products.deleteById(id);
    }

    private void moveToDeleted(Asset a) {
        try {
            Path source = Path.of(props.getImageRoot()).resolve(a.getFilePath());
            if (!Files.exists(source)) {
                return;
            }
            Path target = Path.of(props.getDeletedDir())
                    .resolve(a.getProductId() + "_" + a.getId() + "_" + a.getFileName());
            Files.createDirectories(target.getParent());
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR,
                    "Không chuyển được ảnh " + a.getId() + " sang thư mục đã xoá", e);
        }
    }

    // ================= B5 · thuộc tính =================

    /**
     * Thay CẢ BỘ. Khoá không có trong request sẽ bị xoá.
     * Khoá phải khớp ^[a-z0-9_]{1,50}$ vì nó trở thành tên placeholder {{gia}}.
     */
    public Map<String, String> replaceAttributes(Long id, Map<String, String> attrs) {
        require(id);
        Map<String, String> input = attrs == null ? Map.of() : attrs;

        ValidationFailedException errors = new ValidationFailedException("Dữ liệu không hợp lệ");
        boolean hasError = false;

        for (Map.Entry<String, String> e : input.entrySet()) {
            if (e.getKey() == null || !PlaceholderResolver.KEY_PATTERN.matcher(e.getKey()).matches()) {
                errors.add(String.valueOf(e.getKey()), "khoá chỉ gồm a-z, 0-9 và _, tối đa 50 ký tự");
                hasError = true;
            } else if (e.getValue() != null && e.getValue().length() > 500) {
                errors.add(e.getKey(), "tối đa 500 ký tự");
                hasError = true;
            }
        }
        if (hasError) {
            throw errors;
        }

        attributes.deleteByProductId(id);
        attributes.flush();

        List<ProductAttribute> rows = new ArrayList<>();
        for (Map.Entry<String, String> e : input.entrySet()) {
            ProductAttribute pa = new ProductAttribute();
            pa.setProductId(id);
            pa.setAttrKey(e.getKey());
            pa.setAttrValue(e.getValue());
            rows.add(pa);
        }
        attributes.saveAll(rows);

        return attributeMap(id);
    }

    @Transactional(readOnly = true)
    public Map<String, String> attributeMap(Long productId) {
        Map<String, String> map = new LinkedHashMap<>();
        for (ProductAttribute pa : attributes.findByProductIdOrderByAttrKeyAsc(productId)) {
            map.put(pa.getAttrKey(), pa.getAttrValue());
        }
        return map;
    }

    // ================= 5.5 · hai hàm phụ =================

    @Transactional(readOnly = true)
    public Readiness readiness(Product p) {
        if (p.getStatus() == ProductStatus.HIDDEN) {
            return Readiness.HIDDEN;
        }
        if (p.getStatus() == ProductStatus.DRAFT) {
            return Readiness.DRAFT;
        }
        if (assets.countByProductIdAndEnabledTrue(p.getId()) == 0) {
            return Readiness.MISSING_IMAGE;
        }
        // mẫu dùng được = mẫu riêng HOẶC mẫu dùng chung (product_id IS NULL)
        if (templates.findUsableForProduct(p.getId()).isEmpty()) {
            return Readiness.MISSING_TEMPLATE;
        }
        return Readiness.READY;
    }

    public String lastPostedLabel(LocalDateTime t) {
        if (t == null) {
            return "chưa đăng";
        }
        long days = Duration.between(t.toLocalDate().atStartOfDay(),
                LocalDateTime.now().toLocalDate().atStartOfDay()).toDays();

        if (days <= 0) {
            return "hôm nay";
        }
        if (days == 1) {
            return "hôm qua";
        }
        if (days < 7) {
            return days + " ngày trước";
        }
        return t.format(DAY_MONTH);
    }

    @Transactional(readOnly = true)
    public Product require(Long id) {
        return products.findById(id).orElseThrow(() -> NotFoundException.of("Sản phẩm", id));
    }

    @Transactional(readOnly = true)
    public List<Template> usableTemplates(Long productId) {
        return templates.findUsableForProduct(productId);
    }
}
