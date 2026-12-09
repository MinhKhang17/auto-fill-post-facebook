package com.khohang.setting;

import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** A8 · B16 B17 B18 B19 */
@RestController
@RequestMapping("/api")
public class SettingController {

    private final SettingService settings;
    private final BackupService backup;

    public SettingController(SettingService settings, BackupService backup) {
        this.settings = settings;
        this.backup = backup;
    }

    /** B16 · GET /api/settings */
    @GetMapping("/settings")
    public SettingDtos.View get() {
        return settings.view();
    }

    /** B17 · PUT /api/settings — partial, khoá chỉ đọc bỏ qua im lặng. */
    @PutMapping("/settings")
    public SettingDtos.View update(@RequestBody SettingDtos.UpdateRequest req) {
        return settings.update(req);
    }

    /** B18 · POST /api/backup */
    @PostMapping("/backup")
    public SettingDtos.BackupResponse backupNow() {
        return backup.backupNow();
    }

    /**
     * A8 · GET /api/selectors
     * Cho sửa selector khi Facebook đổi DOM, không cần build lại extension.
     * Trả {} là được — extension dùng bộ mặc định trong content.js.
     */
    @GetMapping("/selectors")
    public Map<String, Object> selectors() {
        return settings.selectors();
    }

    /** B19 · PUT /api/selectors */
    @PutMapping("/selectors")
    public Map<String, Object> saveSelectors(@RequestBody Map<String, Object> body) {
        return settings.saveSelectors(body);
    }
}
