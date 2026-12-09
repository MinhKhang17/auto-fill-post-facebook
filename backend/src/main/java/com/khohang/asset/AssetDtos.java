package com.khohang.asset;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import java.util.List;

public final class AssetDtos {

    private AssetDtos() {
    }

    public record Item(
            Long id,
            String fileName,
            String mime,
            Integer width,
            Integer height,
            Long bytes,
            String groupName,
            int sortOrder,
            boolean enabled,
            int usedCount,
            LocalDateTime lastUsedAt,
            boolean usedRecently,
            String thumbUrl,
            String rawUrl
    ) {
    }

    /** PUT /api/assets/{id} — partial, null = giữ nguyên. */
    public record UpdateRequest(
            Boolean enabled,
            Integer sortOrder,
            String groupName
    ) {
    }

    /** PUT /api/products/{id}/assets/order */
    public record ReorderRequest(
            @NotEmpty(message = "không được để trống")
            List<Long> assetIds
    ) {
    }

    /** POST /api/assets/import-folder */
    public record ImportFolderRequest(
            @NotNull(message = "không được để trống")
            Long productId,

            @NotNull(message = "không được để trống")
            String path,

            String groupName
    ) {
    }

    /** Kết quả upload và import — ba nhóm riêng biệt. */
    public record ImportResult(
            List<Item> added,
            List<Duplicate> duplicates,
            List<Rejected> rejected
    ) {
        public record Duplicate(String fileName, Long existingAssetId, String message) {
        }

        public record Rejected(String fileName, String reason) {
        }
    }

    /** POST /api/assets/open-folder */
    public record OpenFolderResponse(boolean ok, String path, String message) {
    }
}
