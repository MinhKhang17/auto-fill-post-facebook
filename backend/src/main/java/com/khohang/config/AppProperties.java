package com.khohang.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.ArrayList;
import java.util.List;

/** Ánh xạ khối app.* trong application.yml. */
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private String imageRoot = "./images";
    private String backupDir = "./backup";
    private String thumbDir = "./images/_thumbs";
    private String deletedDir = "./images/_deleted";

    /** Chỉ cho import-folder từ dưới các gốc này. Chống path traversal. */
    private List<String> importAllowedRoots = new ArrayList<>();

    /**
     * Công tắc chung cho các lớp bảo mật: đăng nhập (Spring Security), CORS chỉ cho
     * facebook.com, giới hạn thư mục import, open-folder chỉ từ localhost.
     * false = tắt hết để thử MVP. Bật lại trước khi đưa ra ngoài mạng nội bộ.
     */
    private boolean securityEnabled = false;

    /**
     * Origin được phép gọi /api/** từ trình duyệt (CORS), ví dụ
     * chrome-extension://<id>. Hỗ trợ mẫu có dấu * (allowedOriginPatterns).
     * Để trống = cho mọi origin (chỉ nên dùng khi chạy thử trên máy).
     */
    private List<String> corsAllowedOrigins = new ArrayList<>();

    private int resizeWidth = 1200;
    private int jpegQuality = 80;

    public String getImageRoot() { return imageRoot; }
    public void setImageRoot(String v) { this.imageRoot = v; }

    public String getBackupDir() { return backupDir; }
    public void setBackupDir(String v) { this.backupDir = v; }

    public String getThumbDir() { return thumbDir; }
    public void setThumbDir(String v) { this.thumbDir = v; }

    public String getDeletedDir() { return deletedDir; }
    public void setDeletedDir(String v) { this.deletedDir = v; }

    public List<String> getImportAllowedRoots() { return importAllowedRoots; }
    public void setImportAllowedRoots(List<String> v) { this.importAllowedRoots = v; }

    public List<String> getCorsAllowedOrigins() { return corsAllowedOrigins; }
    public void setCorsAllowedOrigins(List<String> v) { this.corsAllowedOrigins = v; }

    public boolean isSecurityEnabled() { return securityEnabled; }
    public void setSecurityEnabled(boolean v) { this.securityEnabled = v; }

    public int getResizeWidth() { return resizeWidth; }
    public void setResizeWidth(int v) { this.resizeWidth = v; }

    public int getJpegQuality() { return jpegQuality; }
    public void setJpegQuality(int v) { this.jpegQuality = v; }
}
