package com.khohang.setting;

import com.khohang.asset.AssetRepository;
import com.khohang.common.exception.ValidationFailedException;
import com.khohang.config.AppProperties;
import com.khohang.product.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional
public class SettingService {

    public static final String KEY_DEFAULT_IMAGE_COUNT = "defaultImageCount";
    public static final String KEY_WARN_IMAGE_COUNT = "warnImageCount";
    public static final String KEY_MAX_IMAGE_COUNT = "maxImageCount";
    public static final String KEY_NO_REPEAT_ASSET_DAYS = "noRepeatAssetDays";
    public static final String KEY_NO_REPEAT_TEMPLATE_DAYS = "noRepeatTemplateDays";
    public static final String KEY_RESIZE_WIDTH = "resizeWidth";
    public static final String KEY_JPEG_QUALITY = "jpegQuality";
    public static final String KEY_WATERMARK_ENABLED = "watermarkEnabled";
    public static final String KEY_WATERMARK_TEXT = "watermarkText";
    public static final String KEY_WATERMARK_POSITION = "watermarkPosition";
    public static final String KEY_LAST_BACKUP_AT = "lastBackupAt";
    /** Đăng nhiều nhóm: nghỉ ngẫu nhiên trong [min, max] giây giữa hai nhóm, và tối đa bao nhiêu bài nhóm mỗi ngày. */
    public static final String KEY_GROUP_DELAY_MIN_SEC = "groupDelayMinSec";
    public static final String KEY_GROUP_DELAY_MAX_SEC = "groupDelayMaxSec";
    public static final String KEY_GROUP_DAILY_LIMIT = "groupDailyLimit";
    public static final int DEFAULT_GROUP_DELAY_MIN_SEC = 120;
    public static final int DEFAULT_GROUP_DELAY_MAX_SEC = 300;
    public static final int DEFAULT_GROUP_DAILY_LIMIT = 10;
    /**
     * Selector Facebook lưu mỗi khoá một dòng với tiền tố này, KHÔNG lưu dạng chuỗi JSON.
     * Lý do: Spring Boot 4 dùng Jackson 3 và đã đổi namespace package, nên code ở đây
     * cố ý không chạm tới lớp nào của Jackson. Spring vẫn tự chuyển Map sang JSON.
     */
    public static final String SELECTOR_PREFIX = "fbsel.";

    /** Hai khoá này là mảng chuỗi — lưu bằng cách nối dòng, đọc thì tách dòng. */
    private static final Set<String> SELECTOR_LIST_KEYS =
            Set.of("composerTriggerText", "photoButtonText");

    private final SettingRepository settings;
    private final ProductRepository products;
    private final AssetRepository assets;
    private final AppProperties props;

    public SettingService(SettingRepository settings, ProductRepository products,
                          AssetRepository assets, AppProperties props) {
        this.settings = settings;
        this.products = products;
        this.assets = assets;
        this.props = props;
    }

    // ================= B16 =================

    @Transactional(readOnly = true)
    public SettingDtos.View view() {
        return new SettingDtos.View(
                Path.of(props.getImageRoot()).toAbsolutePath().toString(),
                Path.of(props.getBackupDir()).toAbsolutePath().toString(),
                intValue(KEY_DEFAULT_IMAGE_COUNT, 4),
                intValue(KEY_WARN_IMAGE_COUNT, 6),
                intValue(KEY_MAX_IMAGE_COUNT, 10),
                intValue(KEY_NO_REPEAT_ASSET_DAYS, 7),
                intValue(KEY_NO_REPEAT_TEMPLATE_DAYS, 3),
                intValue(KEY_RESIZE_WIDTH, props.getResizeWidth()),
                intValue(KEY_JPEG_QUALITY, props.getJpegQuality()),
                Boolean.parseBoolean(stringValue(KEY_WATERMARK_ENABLED, "false")),
                stringValue(KEY_WATERMARK_TEXT, ""),
                watermarkPosition(),
                intValue(KEY_GROUP_DELAY_MIN_SEC, DEFAULT_GROUP_DELAY_MIN_SEC),
                intValue(KEY_GROUP_DELAY_MAX_SEC, DEFAULT_GROUP_DELAY_MAX_SEC),
                intValue(KEY_GROUP_DAILY_LIMIT, DEFAULT_GROUP_DAILY_LIMIT),
                lastBackupAt(),
                new SettingDtos.View.Stats(products.count(), assets.count(), assets.totalBytes()));
    }

    // ================= B17 =================

    /** Partial. Khoá chỉ đọc gửi lên thì bỏ qua im lặng. */
    public SettingDtos.View update(SettingDtos.UpdateRequest req) {
        ValidationFailedException errors = new ValidationFailedException("Dữ liệu không hợp lệ");
        boolean bad = false;

        int maxImages = req.maxImageCount() != null
                ? req.maxImageCount() : intValue(KEY_MAX_IMAGE_COUNT, 10);

        if (req.maxImageCount() != null && outside(req.maxImageCount(), 1, 20)) {
            errors.add("maxImageCount", "phải từ 1 đến 20");
            bad = true;
        }
        if (req.defaultImageCount() != null && outside(req.defaultImageCount(), 1, maxImages)) {
            errors.add("defaultImageCount", "phải từ 1 đến " + maxImages);
            bad = true;
        }
        if (req.warnImageCount() != null && outside(req.warnImageCount(), 1, maxImages)) {
            errors.add("warnImageCount", "phải từ 1 đến " + maxImages);
            bad = true;
        }
        if (req.noRepeatAssetDays() != null && outside(req.noRepeatAssetDays(), 0, 365)) {
            errors.add("noRepeatAssetDays", "phải từ 0 đến 365");
            bad = true;
        }
        if (req.noRepeatTemplateDays() != null && outside(req.noRepeatTemplateDays(), 0, 365)) {
            errors.add("noRepeatTemplateDays", "phải từ 0 đến 365");
            bad = true;
        }
        if (req.resizeWidth() != null && outside(req.resizeWidth(), 400, 4000)) {
            errors.add("resizeWidth", "phải từ 400 đến 4000");
            bad = true;
        }
        if (req.jpegQuality() != null && outside(req.jpegQuality(), 40, 100)) {
            errors.add("jpegQuality", "phải từ 40 đến 100");
            bad = true;
        }
        int delayMin = req.groupDelayMinSec() != null
                ? req.groupDelayMinSec() : intValue(KEY_GROUP_DELAY_MIN_SEC, DEFAULT_GROUP_DELAY_MIN_SEC);
        int delayMax = req.groupDelayMaxSec() != null
                ? req.groupDelayMaxSec() : intValue(KEY_GROUP_DELAY_MAX_SEC, DEFAULT_GROUP_DELAY_MAX_SEC);
        if (req.groupDelayMinSec() != null && outside(req.groupDelayMinSec(), 30, 3600)) {
            errors.add("groupDelayMinSec", "phải từ 30 đến 3600 giây");
            bad = true;
        }
        if (req.groupDelayMaxSec() != null && outside(req.groupDelayMaxSec(), 30, 7200)) {
            errors.add("groupDelayMaxSec", "phải từ 30 đến 7200 giây");
            bad = true;
        }
        if ((req.groupDelayMinSec() != null || req.groupDelayMaxSec() != null) && delayMax < delayMin) {
            errors.add("groupDelayMaxSec", "phải lớn hơn hoặc bằng thời gian nghỉ tối thiểu");
            bad = true;
        }
        if (req.groupDailyLimit() != null && outside(req.groupDailyLimit(), 1, 100)) {
            errors.add("groupDailyLimit", "phải từ 1 đến 100");
            bad = true;
        }
        if (bad) {
            throw errors;
        }

        putIfPresent(KEY_MAX_IMAGE_COUNT, req.maxImageCount());
        putIfPresent(KEY_DEFAULT_IMAGE_COUNT, req.defaultImageCount());
        putIfPresent(KEY_WARN_IMAGE_COUNT, req.warnImageCount());
        putIfPresent(KEY_NO_REPEAT_ASSET_DAYS, req.noRepeatAssetDays());
        putIfPresent(KEY_NO_REPEAT_TEMPLATE_DAYS, req.noRepeatTemplateDays());
        putIfPresent(KEY_RESIZE_WIDTH, req.resizeWidth());
        putIfPresent(KEY_JPEG_QUALITY, req.jpegQuality());
        putIfPresent(KEY_WATERMARK_ENABLED, req.watermarkEnabled());
        putIfPresent(KEY_WATERMARK_TEXT, req.watermarkText());
        putIfPresent(KEY_WATERMARK_POSITION, req.watermarkPosition());
        putIfPresent(KEY_GROUP_DELAY_MIN_SEC, req.groupDelayMinSec());
        putIfPresent(KEY_GROUP_DELAY_MAX_SEC, req.groupDelayMaxSec());
        putIfPresent(KEY_GROUP_DAILY_LIMIT, req.groupDailyLimit());

        return view();
    }

    // ================= A8 B19 · selector =================

    /** Trả {} nếu chưa đặt. Extension dùng bộ mặc định sẵn có trong content.js. */
    @Transactional(readOnly = true)
    public Map<String, Object> selectors() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Setting row : settings.findAll()) {
            if (row.getKey() == null || !row.getKey().startsWith(SELECTOR_PREFIX)) {
                continue;
            }
            String key = row.getKey().substring(SELECTOR_PREFIX.length());
            String value = row.getValue() == null ? "" : row.getValue();

            if (SELECTOR_LIST_KEYS.contains(key)) {
                out.put(key, value.isBlank() ? List.of() : List.of(value.split("\n")));
            } else {
                out.put(key, value);
            }
        }
        return out;
    }

    public Map<String, Object> saveSelectors(Map<String, Object> selectors) {
        // thay cả bộ: xoá dòng cũ trước
        for (Setting row : settings.findAll()) {
            if (row.getKey() != null && row.getKey().startsWith(SELECTOR_PREFIX)) {
                settings.deleteById(row.getKey());
            }
        }
        settings.flush();

        if (selectors == null) {
            return Map.of();
        }
        for (Map.Entry<String, Object> e : selectors.entrySet()) {
            Object v = e.getValue();
            String stored;
            if (v instanceof Collection<?> c) {
                stored = c.stream().map(String::valueOf).collect(Collectors.joining("\n"));
            } else {
                stored = v == null ? "" : String.valueOf(v);
            }
            put(SELECTOR_PREFIX + e.getKey(), stored);
        }
        return selectors();
    }

    // ================= đọc giá trị =================

    @Transactional(readOnly = true)
    public int defaultImageCount() {
        return intValue(KEY_DEFAULT_IMAGE_COUNT, 4);
    }

    @Transactional(readOnly = true)
    public int noRepeatAssetDays() {
        return intValue(KEY_NO_REPEAT_ASSET_DAYS, 7);
    }

    @Transactional(readOnly = true)
    public int noRepeatTemplateDays() {
        return intValue(KEY_NO_REPEAT_TEMPLATE_DAYS, 3);
    }

    @Transactional(readOnly = true)
    public int intValue(String key, int fallback) {
        return settings.findById(key)
                .map(Setting::getValue)
                .map(v -> {
                    try {
                        return Integer.parseInt(v.trim());
                    } catch (NumberFormatException e) {
                        return fallback;
                    }
                })
                .orElse(fallback);
    }

    @Transactional(readOnly = true)
    public String stringValue(String key, String fallback) {
        return settings.findById(key).map(Setting::getValue).orElse(fallback);
    }

    public void put(String key, String value) {
        settings.save(new Setting(key, value));
    }

    // ================= nội bộ =================

    private void putIfPresent(String key, Object value) {
        if (value != null) {
            put(key, String.valueOf(value));
        }
    }

    private boolean outside(int v, int min, int max) {
        return v < min || v > max;
    }

    private WatermarkPosition watermarkPosition() {
        try {
            return WatermarkPosition.valueOf(
                    stringValue(KEY_WATERMARK_POSITION, WatermarkPosition.BOTTOM_RIGHT.name()));
        } catch (IllegalArgumentException e) {
            return WatermarkPosition.BOTTOM_RIGHT;
        }
    }

    private LocalDateTime lastBackupAt() {
        String raw = stringValue(KEY_LAST_BACKUP_AT, null);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(raw);
        } catch (Exception e) {
            return null;
        }
    }

    /** Dùng cho màn Cài đặt: gom các khoá hiện có. */
    @Transactional(readOnly = true)
    public Map<String, String> allRaw() {
        Map<String, String> out = new LinkedHashMap<>();
        settings.findAll().forEach(s -> out.put(s.getKey(), s.getValue()));
        return out;
    }
}
