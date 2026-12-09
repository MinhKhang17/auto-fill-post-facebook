package com.khohang.asset;

import com.khohang.common.ErrorCode;
import com.khohang.common.exception.AppException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.util.List;
import java.util.Set;

/** A4 A5 A7 · B11 B12 B13 B14 B15 */
@RestController
@RequestMapping("/api")
public class AssetController {

    private static final Set<String> LOCALHOST =
            Set.of("127.0.0.1", "0:0:0:0:0:0:0:1", "::1", "localhost");

    private final AssetService service;
    private final com.khohang.config.AppProperties props;

    public AssetController(AssetService service, com.khohang.config.AppProperties props) {
        this.props = props;
        this.service = service;
    }

    /** A4 · GET /api/assets/{id}/raw — byte ảnh thật. Extension fetch endpoint này. */
    @GetMapping("/assets/{id}/raw")
    public ResponseEntity<byte[]> raw(@PathVariable Long id) {
        byte[] data = service.loadRaw(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(service.mimeOf(id)))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .body(data);
    }

    /** A5 · GET /api/assets/{id}/thumb?w=200 */
    @GetMapping("/assets/{id}/thumb")
    public ResponseEntity<byte[]> thumb(@PathVariable Long id,
                                        @RequestParam(defaultValue = "200") int w) {
        byte[] data = service.loadThumb(id, w);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .body(data);
    }

    /**
     * A7 · POST /api/assets/open-folder?productId=1
     *
     * Endpoint này chạy lệnh trên desktop. CORS cho phép origin facebook.com,
     * nhưng origin KHÔNG phải IP nguồn — nên phải chặn thêm theo getRemoteAddr().
     */
    @PostMapping("/assets/open-folder")
    public AssetDtos.OpenFolderResponse openFolder(@RequestParam Long productId,
                                                   HttpServletRequest request) {
        if (props.isSecurityEnabled() && !LOCALHOST.contains(request.getRemoteAddr())) {
            throw new AppException(ErrorCode.PATH_NOT_ALLOWED, "Chỉ cho phép gọi từ localhost");
        }
        return service.openFolder(productId);
    }

    /** B11 · POST /api/products/{productId}/assets — multipart. */
    @PostMapping("/products/{productId}/assets")
    public ResponseEntity<AssetDtos.ImportResult> upload(
            @PathVariable Long productId,
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(required = false) String groupName) {
        return ResponseEntity.status(201).body(service.upload(productId, files, groupName));
    }

    /** B12 · POST /api/assets/import-folder — nhớ chặn path traversal trong service. */
    @PostMapping("/assets/import-folder")
    public AssetDtos.ImportResult importFolder(
            @Valid @RequestBody AssetDtos.ImportFolderRequest req) {
        return service.importFolder(req);
    }

    /** B13 · PUT /api/assets/{id} — partial. */
    @PutMapping("/assets/{id}")
    public AssetDtos.Item update(@PathVariable Long id,
                                 @RequestBody AssetDtos.UpdateRequest req) {
        return service.update(id, req);
    }

    /** B14 · PUT /api/products/{productId}/assets/order — một request cho cả lưới. */
    @PutMapping("/products/{productId}/assets/order")
    public ResponseEntity<Void> reorder(@PathVariable Long productId,
                                        @Valid @RequestBody AssetDtos.ReorderRequest req) {
        service.reorder(productId, req.assetIds());
        return ResponseEntity.noContent().build();
    }

    /** B15 · DELETE /api/assets/{id} */
    @DeleteMapping("/assets/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
