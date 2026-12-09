package com.khohang.filllog;

import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDateTime;
import java.util.Optional;

public interface FillLogRepository extends JpaRepository<FillLog, Long> {

    /**
     * Chống đếm hai lần. Extension có cơ chế inject lại content script rồi gửi lại,
     * nên cùng một lần điền có thể gọi confirm hai lượt.
     */
    Optional<FillLog> findFirstByProductIdAndAssetIdsAndResultAndCreatedAtAfter(
            Long productId, String assetIds, FillResult result, LocalDateTime after);
}
