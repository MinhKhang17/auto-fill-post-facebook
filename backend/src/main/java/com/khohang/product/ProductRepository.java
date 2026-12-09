package com.khohang.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface ProductRepository extends JpaRepository<Product, Long> {

    /** Lọc cho GET /api/products. Tham số null nghĩa là không lọc theo tiêu chí đó. */
    @Query("""
           SELECT p FROM Product p
            WHERE (:status IS NULL OR p.status = :status)
              AND (:type   IS NULL OR p.type   = :type)
              AND (:q      IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY p.name ASC
           """)
    List<Product> search(@Param("status") ProductStatus status,
                         @Param("type") ProductType type,
                         @Param("q") String q);
}
