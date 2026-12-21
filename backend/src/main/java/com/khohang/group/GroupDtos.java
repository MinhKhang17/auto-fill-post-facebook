package com.khohang.group;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

public final class GroupDtos {

    private GroupDtos() {
    }

    public record Item(
            Long id,
            String fbKey,
            String name,
            String fbName,
            String url,
            boolean enabled,
            int postCount,
            LocalDateTime lastPostedAt,
            LocalDateTime lastSeenAt,
            LocalDateTime createdAt
    ) {
        static Item of(FbGroup g) {
            return new Item(g.getId(), g.getFbKey(), g.getName(), g.getFbName(), g.url(), g.isEnabled(),
                    g.getPostCount(), g.getLastPostedAt(), g.getLastSeenAt(), g.getCreatedAt());
        }
    }

    /** Một nhóm extension quét được. Chỉ cần fbKey + tên; link do backend tự dựng. */
    public record Scraped(String fbKey, String name) {
    }

    /** POST /api/groups/import */
    public record ImportRequest(
            @NotNull(message = "không được để trống")
            @Size(max = 2000, message = "tối đa 2000 nhóm mỗi lần")
            List<@Valid Scraped> groups
    ) {
    }

    public record ImportResult(int added, int existing, int skipped, int total) {
    }

    /** PUT /api/groups/{id} — partial. */
    public record UpdateRequest(
            @Size(max = 300, message = "tối đa 300 ký tự")
            String name,
            Boolean enabled
    ) {
    }

    /** POST /api/groups/{id}/posted */
    public record PostedRequest(Long productId) {
    }

    /** GET /api/groups/quota — extension hỏi trước mỗi nhóm. */
    public record Quota(
            int dailyLimit,
            long usedToday,
            long remaining,
            int delayMinSec,
            int delayMaxSec
    ) {
    }
}
