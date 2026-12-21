package com.khohang.setting;

import java.time.LocalDateTime;

public final class SettingDtos {

    private SettingDtos() {
    }

    /** GET /api/settings. imageRoot, backupDir, lastBackupAt, stats là CHỈ ĐỌC. */
    public record View(
            String imageRoot,
            String backupDir,
            int defaultImageCount,
            int warnImageCount,
            int maxImageCount,
            int noRepeatAssetDays,
            int noRepeatTemplateDays,
            int resizeWidth,
            int jpegQuality,
            boolean watermarkEnabled,
            String watermarkText,
            WatermarkPosition watermarkPosition,
            int groupDelayMinSec,
            int groupDelayMaxSec,
            int groupDailyLimit,
            LocalDateTime lastBackupAt,
            Stats stats
    ) {
        public record Stats(long productCount, long assetCount, long diskBytes) {
        }
    }

    /** PUT /api/settings — partial. Khoá chỉ đọc gửi lên thì bỏ qua im lặng. */
    public record UpdateRequest(
            Integer defaultImageCount,
            Integer warnImageCount,
            Integer maxImageCount,
            Integer noRepeatAssetDays,
            Integer noRepeatTemplateDays,
            Integer resizeWidth,
            Integer jpegQuality,
            Boolean watermarkEnabled,
            String watermarkText,
            WatermarkPosition watermarkPosition,
            Integer groupDelayMinSec,
            Integer groupDelayMaxSec,
            Integer groupDailyLimit
    ) {
    }

    /** POST /api/backup */
    public record BackupResponse(boolean ok, String file, long bytes, LocalDateTime at) {
    }
}
