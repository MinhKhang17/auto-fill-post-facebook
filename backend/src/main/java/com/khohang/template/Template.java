package com.khohang.template;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** productId == null nghĩa là mẫu dùng chung cho mọi sản phẩm. */
@Entity
@Table(name = "template", indexes = {
        @Index(name = "ix_template_product_enabled", columnList = "product_id,enabled")
})
@Getter
@Setter
public class Template {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id")
    private Long productId;

    /** Chứa Spintax {a|b} và placeholder {{ten}}. Render: Spintax TRƯỚC, placeholder SAU. */
    @Column(nullable = false, length = 2000)
    private String title;

    @Column(length = 500)
    private String hashtags;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(nullable = false)
    private int usedCount = 0;

    private LocalDateTime lastUsedAt;
}
