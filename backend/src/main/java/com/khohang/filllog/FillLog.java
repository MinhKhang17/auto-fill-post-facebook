package com.khohang.filllog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** Nhật ký mỗi lần điền bài. Dùng để chống đếm hai lần trong 60 giây. */
@Entity
@Table(name = "fill_log", indexes = {
        @Index(name = "ix_filllog_product_created", columnList = "product_id,created_at")
})
@Getter
@Setter
public class FillLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "template_id")
    private Long templateId;

    /** CSV theo đúng thứ tự người dùng sắp, ví dụ "19,12,31,22". */
    @Column(name = "asset_ids", length = 500)
    private String assetIds;

    @Column(length = 4000)
    private String text;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FillResult result;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
