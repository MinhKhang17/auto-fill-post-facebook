package com.khohang.product;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ProductAttributeRepository extends JpaRepository<ProductAttribute, Long> {

    List<ProductAttribute> findByProductIdOrderByAttrKeyAsc(Long productId);

    void deleteByProductId(Long productId);
}
