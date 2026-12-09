package com.khohang.product;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/**
 * Thuộc tính tự do: gia, khau_phan, khu_vuc, dien_tich...
 * Nhờ bảng này mà không cần cột cứng cho từng loại hàng.
 *
 * attrKey trở thành tên placeholder {{gia}} nên phải khớp ^[a-z0-9_]{1,50}$.
 */
@Entity
@Table(name = "product_attribute", uniqueConstraints = {
        @UniqueConstraint(name = "uq_attr_product_key", columnNames = {"product_id", "attr_key"})
})
@Getter
@Setter
public class ProductAttribute {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "attr_key", nullable = false, length = 50)
    private String attrKey;

    @Column(name = "attr_value", length = 500)
    private String attrValue;
}
