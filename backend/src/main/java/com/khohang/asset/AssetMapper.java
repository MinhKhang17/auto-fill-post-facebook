package com.khohang.asset;

import com.khohang.draft.DraftDtos;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** Chuyển Asset sang DTO. Dùng chung bởi ProductService, AssetService và DraftService. */
@Component
public class AssetMapper {

    public static String rawUrl(Long id) {
        return "/api/assets/" + id + "/raw";
    }

    public static String thumbUrl(Long id) {
        return "/api/assets/" + id + "/thumb";
    }

    /** usedRecently quyết định viền đỏ ở UI. Backend tính sẵn, client không phải so ngày. */
    public AssetDtos.Item toItem(Asset a, int noRepeatDays) {
        boolean recent = a.getLastUsedAt() != null
                && a.getLastUsedAt().isAfter(LocalDateTime.now().minusDays(noRepeatDays));

        return new AssetDtos.Item(
                a.getId(), a.getFileName(), a.getMime(),
                a.getWidth(), a.getHeight(), a.getBytes(),
                a.getGroupName(), a.getSortOrder(), a.isEnabled(),
                a.getUsedCount(), a.getLastUsedAt(), recent,
                thumbUrl(a.getId()), rawUrl(a.getId()));
    }

    public DraftDtos.DraftImage toDraftImage(Asset a) {
        return new DraftDtos.DraftImage(
                a.getId(), rawUrl(a.getId()), thumbUrl(a.getId()),
                a.getFileName(), a.getMime(),
                a.getUsedCount(), a.getLastUsedAt());
    }
}
