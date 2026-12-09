package com.khohang.asset;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AssetRepository extends JpaRepository<Asset, Long> {

    List<Asset> findByProductIdOrderBySortOrderAscIdAsc(Long productId);

    List<Asset> findByProductIdAndEnabledTrue(Long productId);

    /** Ảnh đại diện cho màn danh sách: enabled, sortOrder nhỏ nhất. */
    Optional<Asset> findFirstByProductIdAndEnabledTrueOrderBySortOrderAscIdAsc(Long productId);

    long countByProductId(Long productId);

    long countByProductIdAndEnabledTrue(Long productId);

    List<Asset> findByProductIdAndPhashIsNotNull(Long productId);

    void deleteByProductId(Long productId);

    /**
     * Bốc ảnh theo luật ít dùng nhất. Xem API_CONTRACT.md mục 5.4.
     *
     * RAND() là hàm của H2 — phải dùng nativeQuery, JPQL không diễn đạt được.
     * Random thuần sẽ cho kỳ vọng 4 x 4/10 = 1,6 ảnh trùng với bài trước.
     */
    @Query(value = """
           SELECT * FROM asset
            WHERE product_id = :productId AND enabled = TRUE
            ORDER BY used_count ASC,
                     last_used_at ASC NULLS FIRST,
                     RAND()
            LIMIT :limit
           """, nativeQuery = true)
    List<Asset> pickLeastUsed(@Param("productId") Long productId,
                              @Param("limit") int limit);

    /**
     * Phần còn lại cho "pool", SẮP THEO CÙNG THỨ TỰ ƯU TIÊN.
     * Nhờ vậy client bấm ↻ chỉ cần lấy phần tử đầu pool là vẫn đúng luật.
     */
    @Query(value = """
           SELECT * FROM asset
            WHERE product_id = :productId AND enabled = TRUE
              AND id NOT IN (:excludeIds)
            ORDER BY used_count ASC,
                     last_used_at ASC NULLS FIRST,
                     RAND()
           """, nativeQuery = true)
    List<Asset> poolExcluding(@Param("productId") Long productId,
                              @Param("excludeIds") List<Long> excludeIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
           UPDATE Asset a
              SET a.usedCount = a.usedCount + 1, a.lastUsedAt = :now
            WHERE a.id IN :ids
           """)
    int markUsed(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now);

    @Query("SELECT COALESCE(SUM(a.bytes), 0) FROM Asset a")
    long totalBytes();
}
