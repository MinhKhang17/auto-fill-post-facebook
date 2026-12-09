package com.khohang.template;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public final class TemplateDtos {

    private TemplateDtos() {
    }

    /** POST /api/products/{id}/templates · PUT /api/templates/{id} */
    public record SaveRequest(
            @NotBlank(message = "không được để trống")
            @Size(max = 2000, message = "tối đa 2000 ký tự")
            String title,

            @Size(max = 500, message = "tối đa 500 ký tự")
            String hashtags,

            Boolean enabled
    ) {
    }

    public record Item(
            Long id,
            Long productId,
            String title,
            String hashtags,
            boolean enabled,
            int usedCount,
            LocalDateTime lastUsedAt,
            int charCount
    ) {
    }

    /** POST /api/templates/preview — nhận title ĐANG GÕ, chưa lưu. */
    public record PreviewRequest(
            @NotNull(message = "không được để trống")
            Long productId,

            @NotBlank(message = "không được để trống")
            String title,

            String hashtags
    ) {
    }

    public record PreviewResponse(
            String text,
            int charCount,
            List<String> unknownPlaceholders
    ) {
    }
}
