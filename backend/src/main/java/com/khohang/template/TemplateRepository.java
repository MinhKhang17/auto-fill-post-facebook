package com.khohang.template;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;

public interface TemplateRepository extends JpaRepository<Template, Long> {

    List<Template> findByProductIdOrderByIdAsc(Long productId);

    /** Mẫu dùng chung: product_id IS NULL. */
    List<Template> findByProductIdIsNullOrderByIdAsc();

    long countByProductIdAndEnabledTrue(Long productId);

    /**
     * Mẫu dùng được cho một sản phẩm = mẫu riêng của nó HOẶC mẫu dùng chung.
     * Sắp theo ít dùng nhất để GET /api/drafts lấy 3 mẫu đầu sinh variants.
     */
    @Query("""
           SELECT t FROM Template t
            WHERE t.enabled = true
              AND (t.productId = :productId OR t.productId IS NULL)
            ORDER BY t.usedCount ASC, t.lastUsedAt ASC NULLS FIRST
           """)
    List<Template> findUsableForProduct(@Param("productId") Long productId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
           UPDATE Template t
              SET t.usedCount = t.usedCount + 1, t.lastUsedAt = :now
            WHERE t.id = :id
           """)
    int markUsed(@Param("id") Long id, @Param("now") LocalDateTime now);

    void deleteByProductId(Long productId);
}
