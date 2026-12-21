package com.khohang.group;

import com.khohang.common.exception.NotFoundException;
import com.khohang.common.exception.ValidationFailedException;
import com.khohang.setting.SettingService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@Transactional
public class GroupService {

    /** "Hôm nay" tính theo giờ Việt Nam, kể cả khi máy chủ chạy giờ UTC. */
    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    /** id số hoặc slug của nhóm, đúng kiểu Facebook cho phép trong link. */
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._-]{1,120}");

    /** Những đường dẫn /groups/<x> không phải là một nhóm. */
    private static final Set<String> RESERVED = Set.of(
            "joins", "feed", "discover", "create", "notifications", "search",
            "category", "your_groups", "membership", "browse", "you", "requests");

    private final FbGroupRepository groups;
    private final GroupPostRepository posts;
    private final SettingService settings;

    public GroupService(FbGroupRepository groups, GroupPostRepository posts, SettingService settings) {
        this.groups = groups;
        this.posts = posts;
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public List<GroupDtos.Item> list(boolean enabledOnly) {
        return groups.findAllByOrderByEnabledDescNameAsc().stream()
                .filter(g -> !enabledOnly || g.isEnabled())
                .map(GroupDtos.Item::of)
                .toList();
    }

    /**
     * Gộp danh sách vừa quét. Nhóm mới thêm vào ở trạng thái TẮT.
     * Nhóm đã có thì giữ nguyên tên hiển thị và bật/tắt người dùng đã sửa;
     * chỉ cập nhật tên trên Facebook (fbName) và lastSeenAt.
     */
    public GroupDtos.ImportResult importScraped(List<GroupDtos.Scraped> scraped) {
        LocalDateTime now = LocalDateTime.now(ZONE);
        int added = 0, existing = 0, skipped = 0;
        Set<String> seen = new HashSet<>();
        for (GroupDtos.Scraped s : scraped) {
            String key = s == null || s.fbKey() == null ? "" : s.fbKey().trim();
            String name = s == null || s.name() == null ? "" : s.name().trim().replaceAll("\\s+", " ");
            if (!KEY.matcher(key).matches() || RESERVED.contains(key.toLowerCase()) || !seen.add(key)) {
                skipped++;
                continue;
            }
            if (name.length() > 300) {
                name = name.substring(0, 300);
            }
            FbGroup g = groups.findByFbKey(key).orElse(null);
            if (g != null) {
                g.setLastSeenAt(now);
                if (!name.isEmpty()) {
                    g.setFbName(name);
                }
                existing++;
                continue;
            }
            g = new FbGroup();
            g.setFbKey(key);
            g.setName(name.isEmpty() ? "Nhóm " + key : name);
            g.setFbName(name.isEmpty() ? null : name);
            g.setLastSeenAt(now);
            groups.save(g);
            added++;
        }
        return new GroupDtos.ImportResult(added, existing, skipped, (int) groups.count());
    }

    public GroupDtos.Item update(Long id, GroupDtos.UpdateRequest req) {
        FbGroup g = find(id);
        if (req.name() != null) {
            String name = req.name().trim();
            if (name.isEmpty()) {
                throw new ValidationFailedException("Dữ liệu không hợp lệ").add("name", "không được để trống");
            }
            g.setName(name);
        }
        if (req.enabled() != null) {
            g.setEnabled(req.enabled());
        }
        return GroupDtos.Item.of(g);
    }

    public void delete(Long id) {
        FbGroup g = find(id);
        posts.deleteByGroupId(g.getId());
        groups.delete(g);
    }

    /** Người dùng đã bấm Đăng xong trong nhóm này. */
    public GroupDtos.Quota markPosted(Long id, Long productId) {
        FbGroup g = find(id);
        LocalDateTime now = LocalDateTime.now(ZONE);
        g.setPostCount(g.getPostCount() + 1);
        g.setLastPostedAt(now);

        GroupPost p = new GroupPost();
        p.setGroupId(g.getId());
        p.setProductId(productId);
        p.setCreatedAt(now);
        posts.save(p);
        return quota();
    }

    @Transactional(readOnly = true)
    public GroupDtos.Quota quota() {
        int limit = settings.intValue(SettingService.KEY_GROUP_DAILY_LIMIT, SettingService.DEFAULT_GROUP_DAILY_LIMIT);
        long used = posts.countByCreatedAtGreaterThanEqual(LocalDate.now(ZONE).atStartOfDay());
        return new GroupDtos.Quota(limit, used, Math.max(0, limit - used),
                settings.intValue(SettingService.KEY_GROUP_DELAY_MIN_SEC, SettingService.DEFAULT_GROUP_DELAY_MIN_SEC),
                settings.intValue(SettingService.KEY_GROUP_DELAY_MAX_SEC, SettingService.DEFAULT_GROUP_DELAY_MAX_SEC));
    }

    private FbGroup find(Long id) {
        return groups.findById(id).orElseThrow(() -> NotFoundException.of("nhóm", id));
    }
}
