package com.khohang.asset;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "asset", indexes = {
        @Index(name = "ix_asset_product_enabled", columnList = "product_id,enabled"),
        @Index(name = "ix_asset_phash", columnList = "phash")
})
@Getter
@Setter
public class Asset {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    /** Đường dẫn TƯƠNG ĐỐI với app.image-root. Không lưu blob trong DB. */
    @Column(name = "file_path", nullable = false, length = 500)
    private String filePath;

    /** Extension cần tên này để new File([blob], fileName). */
    @Column(name = "file_name", nullable = false, length = 200)
    private String fileName;

    @Column(length = 50)
    private String mime;

    private Integer width;
    private Integer height;
    private Long bytes;

    /** dHash 64 bit dạng hex 16 ký tự. Chống trùng khi import. */
    @Column(length = 32)
    private String phash;

    @Column(name = "group_name", length = 50)
    private String groupName;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 0;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(nullable = false)
    private int usedCount = 0;

    private LocalDateTime lastUsedAt;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
