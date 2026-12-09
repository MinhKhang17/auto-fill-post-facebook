package com.khohang.product;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** DTO cho nhóm endpoint /api/products. Gom một file để khỏi nổ số lượng file. */
public final class ProductDtos {

    private ProductDtos() {
    }

    /** POST + PUT /api/products */
    public record SaveRequest(
            @NotBlank(message = "không được để trống")
            @Size(max = 200, message = "tối đa 200 ký tự")
            String name,

            @NotNull(message = "không được để trống")
            ProductType type,

            ProductStatus status,

            @Size(max = 2000, message = "tối đa 2000 ký tự")
            String note
    ) {
    }

    /** Một dòng trong GET /api/products */
    public record ListItem(
            Long id,
            String name,
            ProductType type,
            ProductStatus status,
            Readiness readiness,
            String thumbUrl,
            long assetCount,
            long enabledAssetCount,
            long templateCount,
            LocalDateTime lastPostedAt,
            String lastPostedLabel
    ) {
    }

    /** GET /api/products/{id} */
    public record Detail(
            Long id,
            String name,
            ProductType type,
            ProductStatus status,
            Readiness readiness,
            String note,
            LocalDateTime lastPostedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            Map<String, String> attributes,
            List<com.khohang.template.TemplateDtos.Item> templates,
            List<com.khohang.asset.AssetDtos.Item> assets
    ) {
    }
}
