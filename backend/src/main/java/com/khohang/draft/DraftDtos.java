package com.khohang.draft;

import com.khohang.filllog.FillResult;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import java.util.List;

public final class DraftDtos {

    private DraftDtos() {
    }

    /** Ảnh trong draft — rút gọn, chỉ những gì extension cần. */
    public record DraftImage(
            Long id,
            String rawUrl,
            String thumbUrl,
            String fileName,
            String mime,
            int usedCount,
            LocalDateTime lastUsedAt
    ) {
    }

    /**
     * GET /api/drafts?productId=1 — một request trả đủ mọi thứ popup cần.
     *
     * pool PHẢI sắp theo cùng thứ tự ưu tiên như selected.
     * Nhờ vậy client bấm ↻ chỉ cần lấy phần tử đầu pool.
     */
    public record DraftResponse(
            Long productId,
            String productName,
            Long templateId,
            int imageTarget,
            List<String> variants,
            List<DraftImage> selected,
            List<DraftImage> pool
    ) {
    }

    /** POST /api/drafts/confirm */
    public record ConfirmRequest(
            @NotNull(message = "không được để trống")
            Long productId,

            Long templateId,

            @NotEmpty(message = "không được để trống")
            List<Long> assetIds,

            String text,

            @NotNull(message = "không được để trống")
            FillResult result
    ) {
    }

    public record ConfirmResponse(
            boolean ok,
            Long fillLogId,
            int updatedAssets,
            boolean updatedTemplate,
            boolean duplicateIgnored,
            LocalDateTime productLastPostedAt
    ) {
    }
}
