package com.khohang.extension;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * API cho trang tải extension (thư mục landing/ ở gốc repo, host trên Vercel).
 *
 *   GET /api/extension/info       -> phiên bản, dung lượng, tên file của gói
 *   GET /api/extension/download   -> file .zip của extension_ui (không kèm khoá .pem)
 */
@RestController
public class ExtensionController {

    private final ExtensionPackageService packages;

    public ExtensionController(ExtensionPackageService packages) {
        this.packages = packages;
    }

    @GetMapping("/api/extension/info")
    public Map<String, Object> info() {
        ExtensionPackageService.Package p = packages.currentPackage();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("version", p.version());
        body.put("fileName", p.fileName());
        body.put("sizeBytes", p.bytes().length);
        body.put("fileCount", p.fileCount());
        body.put("updatedAt", p.updatedAt().toString());
        body.put("downloadUrl", "/api/extension/download");
        return body;
    }

    @GetMapping("/api/extension/download")
    public ResponseEntity<byte[]> download() {
        ExtensionPackageService.Package p = packages.currentPackage();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .contentLength(p.bytes().length)
                .cacheControl(CacheControl.noCache())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(p.fileName()).build().toString())
                .body(p.bytes());
    }
}
