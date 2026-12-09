package com.khohang.asset;

import com.khohang.common.ErrorCode;
import com.khohang.common.exception.AppException;
import com.khohang.common.exception.AssetNotInProductException;
import com.khohang.common.exception.NotFoundException;
import com.khohang.common.exception.PathNotAllowedException;
import com.khohang.config.AppProperties;
import com.khohang.image.ImageService;
import com.khohang.image.PerceptualHash;
import com.khohang.product.ProductService;
import com.khohang.setting.SettingService;
import com.khohang.setting.WatermarkPosition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class AssetService {

    private static final Logger log = LoggerFactory.getLogger(AssetService.class);

    private final AssetRepository assets;
    private final AssetMapper mapper;
    private final ImageService images;
    private final PerceptualHash phash;
    private final AppProperties props;
    private final SettingService settings;
    private final ProductService productService;

    public AssetService(AssetRepository assets, AssetMapper mapper, ImageService images,
                        PerceptualHash phash, AppProperties props,
                        SettingService settings, ProductService productService) {
        this.assets = assets;
        this.mapper = mapper;
        this.images = images;
        this.phash = phash;
        this.props = props;
        this.settings = settings;
        this.productService = productService;
    }

    // ================= B11 · upload =================

    public AssetDtos.ImportResult upload(Long productId, List<MultipartFile> files, String groupName) {
        productService.require(productId);

        List<AssetDtos.Item> added = new ArrayList<>();
        List<AssetDtos.ImportResult.Duplicate> duplicates = new ArrayList<>();
        List<AssetDtos.ImportResult.Rejected> rejected = new ArrayList<>();

        if (files != null) {
            for (MultipartFile f : files) {
                String name = f.getOriginalFilename() != null ? f.getOriginalFilename() : "anh.jpg";
                try {
                    ingest(productId, f.getBytes(), name, groupName, added, duplicates, rejected);
                } catch (IOException e) {
                    rejected.add(new AssetDtos.ImportResult.Rejected(name, "Không đọc được tệp"));
                }
            }
        }
        return new AssetDtos.ImportResult(added, duplicates, rejected);
    }

    // ================= B12 · import folder =================

    public AssetDtos.ImportResult importFolder(AssetDtos.ImportFolderRequest req) {
        productService.require(req.productId());
        Path folder = requireAllowedPath(req.path());

        List<AssetDtos.Item> added = new ArrayList<>();
        List<AssetDtos.ImportResult.Duplicate> duplicates = new ArrayList<>();
        List<AssetDtos.ImportResult.Rejected> rejected = new ArrayList<>();

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder)) {
            for (Path file : stream) {
                if (!Files.isRegularFile(file)) {
                    continue;
                }
                String name = file.getFileName().toString();
                try {
                    ingest(req.productId(), Files.readAllBytes(file), name,
                            req.groupName(), added, duplicates, rejected);
                } catch (IOException e) {
                    rejected.add(new AssetDtos.ImportResult.Rejected(name, "Không đọc được tệp"));
                }
            }
        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR, "Không đọc được thư mục: " + req.path(), e);
        }
        return new AssetDtos.ImportResult(added, duplicates, rejected);
    }

    /**
     * BẮT BUỘC: path do người dùng nhập và backend đọc ổ đĩa.
     * Không có kiểm tra này thì path = "C:/Windows/System32" sẽ được quét.
     */
    private Path requireAllowedPath(String raw) {
        Path real;
        try {
            real = Path.of(raw).toRealPath();
        } catch (IOException e) {
            throw new AppException(ErrorCode.PATH_NOT_ALLOWED, "Thư mục không tồn tại: " + raw);
        }
        if (!Files.isDirectory(real)) {
            throw new AppException(ErrorCode.PATH_NOT_ALLOWED, "Không phải thư mục: " + raw);
        }

        // Bản MVP thử nghiệm: tắt bảo mật thì cho import từ bất kỳ thư mục nào
        if (!props.isSecurityEnabled()) {
            return real;
        }

        List<String> roots = props.getImportAllowedRoots();
        if (roots == null || roots.isEmpty()) {
            throw new AppException(ErrorCode.PATH_NOT_ALLOWED,
                    "Chưa cấu hình app.import-allowed-roots nên import bị chặn");
        }
        for (String root : roots) {
            try {
                if (real.startsWith(Path.of(root).toRealPath())) {
                    return real;
                }
            } catch (IOException ignored) {
                // gốc không tồn tại trên máy này — bỏ qua
            }
        }
        throw new PathNotAllowedException(roots);
    }

    // ================= pipeline dùng chung =================

    private void ingest(Long productId, byte[] raw, String originalName, String groupName,
                        List<AssetDtos.Item> added,
                        List<AssetDtos.ImportResult.Duplicate> duplicates,
                        List<AssetDtos.ImportResult.Rejected> rejected) {

        if (raw == null || raw.length == 0) {
            rejected.add(new AssetDtos.ImportResult.Rejected(originalName, "Tệp rỗng"));
            return;
        }
        // 1. mime thật bằng magic bytes, không tin Content-Type
        if (!images.isSupportedImage(raw)) {
            rejected.add(new AssetDtos.ImportResult.Rejected(
                    originalName, images.unsupportedReason(raw)));
            return;
        }

        int width = settings.intValue(SettingService.KEY_RESIZE_WIDTH, props.getResizeWidth());
        int quality = settings.intValue(SettingService.KEY_JPEG_QUALITY, props.getJpegQuality());

        // 2. resize
        byte[] processed = images.resize(raw, width, quality);

        // 3. watermark
        if ("true".equalsIgnoreCase(settings.stringValue(SettingService.KEY_WATERMARK_ENABLED, "false"))) {
            String text = settings.stringValue(SettingService.KEY_WATERMARK_TEXT, "");
            WatermarkPosition pos = WatermarkPosition.valueOf(
                    settings.stringValue(SettingService.KEY_WATERMARK_POSITION, "BOTTOM_RIGHT"));
            processed = images.watermark(processed, text, pos, quality);
        }

        // 4. dHash
        long hash = phash.hash(images.read(processed));

        // 5. chống trùng — chỉ so trong CÙNG sản phẩm
        for (Asset existing : assets.findByProductIdAndPhashIsNotNull(productId)) {
            try {
                if (phash.isDuplicate(hash, phash.fromHex(existing.getPhash()))) {
                    duplicates.add(new AssetDtos.ImportResult.Duplicate(
                            originalName, existing.getId(), "Trùng với ảnh đã có"));
                    return;
                }
            } catch (NumberFormatException ignored) {
                // phash cũ bị hỏng — bỏ qua, coi như không trùng
            }
        }

        // 6. ghi file rồi insert
        ImageService.Dimensions dim = images.dimensions(processed);
        String fileName = uniqueFileName(productId, originalName);
        String relative = productId + "/" + fileName;

        try {
            Path target = Path.of(props.getImageRoot()).resolve(relative);
            Files.createDirectories(target.getParent());
            Files.write(target, processed);
        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR, "Không ghi được ảnh " + relative, e);
        }

        Asset a = new Asset();
        a.setProductId(productId);
        a.setFilePath(relative);
        a.setFileName(fileName);
        a.setMime("image/jpeg");
        a.setWidth(dim.width());
        a.setHeight(dim.height());
        a.setBytes((long) processed.length);
        a.setPhash(phash.toHex(hash));
        a.setGroupName(groupName);
        a.setSortOrder((int) assets.countByProductId(productId) + 1);
        assets.save(a);

        added.add(mapper.toItem(a, settings.noRepeatAssetDays()));
    }

    /** Luôn xuất JPEG nên đổi đuôi thành .jpg. Trùng tên thì thêm hậu tố. */
    private String uniqueFileName(Long productId, String originalName) {
        String base = originalName.toLowerCase(Locale.ROOT)
                .replaceAll("\\.[a-z0-9]+$", "")
                .replaceAll("[^a-z0-9._-]+", "-")
                .replaceAll("^-+|-+$", "");
        if (base.isBlank()) {
            base = "anh";
        }
        if (base.length() > 60) {
            base = base.substring(0, 60);
        }

        Path dir = Path.of(props.getImageRoot()).resolve(String.valueOf(productId));
        String candidate = base + ".jpg";
        int n = 2;
        while (Files.exists(dir.resolve(candidate))) {
            candidate = base + "-" + n++ + ".jpg";
        }
        return candidate;
    }

    // ================= A4 A5 · phục vụ ảnh =================

    @Transactional(readOnly = true)
    public byte[] loadRaw(Long id) {
        Asset a = require(id);
        Path file = Path.of(props.getImageRoot()).resolve(a.getFilePath());
        try {
            return Files.readAllBytes(file);
        } catch (NoSuchFileException e) {
            throw NotFoundException.of("Tệp ảnh của ảnh", id);
        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR, "Không đọc được ảnh " + id, e);
        }
    }

    /** Sinh lần đầu rồi cache ra {thumb-dir}/{id}_{w}.jpg. Lần sau đọc cache. */
    @Transactional(readOnly = true)
    public byte[] loadThumb(Long id, int width) {
        int w = Math.max(40, Math.min(1200, width));
        Path cache = Path.of(props.getThumbDir()).resolve(id + "_" + w + ".jpg");

        try {
            if (Files.exists(cache)) {
                return Files.readAllBytes(cache);
            }
            byte[] thumb = images.resize(loadRaw(id), w, 78);
            Files.createDirectories(cache.getParent());
            Files.write(cache, thumb);
            return thumb;
        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR, "Không tạo được thumbnail cho ảnh " + id, e);
        }
    }

    @Transactional(readOnly = true)
    public String mimeOf(Long id) {
        String mime = require(id).getMime();
        return mime != null ? mime : "image/jpeg";
    }

    // ================= B13 B14 B15 =================

    /** Partial — field null nghĩa là giữ nguyên. */
    public AssetDtos.Item update(Long id, AssetDtos.UpdateRequest req) {
        Asset a = require(id);
        if (req.enabled() != null) {
            a.setEnabled(req.enabled());
        }
        if (req.sortOrder() != null) {
            a.setSortOrder(req.sortOrder());
        }
        if (req.groupName() != null) {
            a.setGroupName(req.groupName().isBlank() ? null : req.groupName());
        }
        assets.save(a);
        return mapper.toItem(a, settings.noRepeatAssetDays());
    }

    /** Một request cho cả lưới, không phải N request. */
    public void reorder(Long productId, List<Long> assetIds) {
        productService.require(productId);

        List<Asset> owned = assets.findByProductIdOrderBySortOrderAscIdAsc(productId);
        List<Long> ownedIds = owned.stream().map(Asset::getId).toList();

        for (Long id : assetIds) {
            if (!ownedIds.contains(id)) {
                throw new AssetNotInProductException(id, productId);
            }
        }

        int order = 1;
        for (Long id : assetIds) {
            Asset a = owned.stream().filter(x -> x.getId().equals(id)).findFirst().orElseThrow();
            a.setSortOrder(order++);
            assets.save(a);
        }
    }

    /** File chuyển sang app.deleted-dir, thumb cache bị xoá. */
    public void delete(Long id) {
        Asset a = require(id);

        try {
            Path source = Path.of(props.getImageRoot()).resolve(a.getFilePath());
            if (Files.exists(source)) {
                Path target = Path.of(props.getDeletedDir())
                        .resolve(a.getProductId() + "_" + a.getId() + "_" + a.getFileName());
                Files.createDirectories(target.getParent());
                Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
            }
            clearThumbCache(id);
        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR, "Không chuyển được ảnh " + id, e);
        }

        assets.delete(a);
    }

    private void clearThumbCache(Long id) throws IOException {
        Path dir = Path.of(props.getThumbDir());
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, id + "_*.jpg")) {
            for (Path p : stream) {
                Files.deleteIfExists(p);
            }
        }
    }

    // ================= A7 · mở folder =================

    /**
     * Chạy được khi backend ở cùng máy với người dùng.
     * Trong Docker hoặc Ubuntu server không có desktop -> trả ok=false kèm path,
     * client vẫn hiện đường dẫn cho người dùng tự mở.
     */
    @Transactional(readOnly = true)
    public AssetDtos.OpenFolderResponse openFolder(Long productId) {
        productService.require(productId);

        Path folder = Path.of(props.getImageRoot()).resolve(String.valueOf(productId));
        String shown = folder.toAbsolutePath().toString();

        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            return new AssetDtos.OpenFolderResponse(false, shown, "Không tạo được thư mục");
        }

        if (!Desktop.isDesktopSupported()
                || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            return new AssetDtos.OpenFolderResponse(false, shown,
                    "Máy chạy backend không có desktop — hãy mở đường dẫn này bằng tay");
        }
        try {
            Desktop.getDesktop().open(folder.toFile());
            return new AssetDtos.OpenFolderResponse(true, shown, null);
        } catch (IOException | UnsupportedOperationException e) {
            log.warn("Không mở được thư mục {}", shown, e);
            return new AssetDtos.OpenFolderResponse(false, shown, "Không mở được cửa sổ thư mục");
        }
    }

    @Transactional(readOnly = true)
    public Asset require(Long id) {
        return assets.findById(id).orElseThrow(() -> NotFoundException.of("Ảnh", id));
    }
}
