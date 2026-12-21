package com.khohang.group;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Một nhóm Facebook mà người dùng đã tham gia, do extension quét từ trang
 * facebook.com/groups/joins. Chỉ nhóm đang bật (enabled) mới hiện trong popup
 * khi đăng nhiều nhóm.
 */
@Entity
@Table(name = "fb_group", uniqueConstraints = {
        @UniqueConstraint(name = "ux_fb_group_key", columnNames = "fb_key")
})
@Getter
@Setter
public class FbGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Phần sau /groups/ trong link: id số hoặc tên rút gọn (slug). */
    @Column(name = "fb_key", nullable = false, length = 120)
    private String fbKey;

    /** Tên hiển thị, người dùng sửa được trong trang quản lý. */
    @Column(nullable = false, length = 300)
    private String name;

    /**
     * Tên đúng như trên Facebook ở lần quét gần nhất. Extension so tên này với tiêu đề
     * trang nhóm trước khi điền, để không bao giờ điền nhầm nhóm.
     */
    @Column(name = "fb_name", length = 300)
    private String fbName;

    /** Mặc định TẮT: người dùng tự chọn nhóm nào được phép đăng. */
    @Column(nullable = false)
    private boolean enabled = false;

    @Column(nullable = false)
    private int postCount = 0;

    private LocalDateTime lastPostedAt;

    /** Lần quét gần nhất còn thấy nhóm này trong danh sách đã tham gia. */
    private LocalDateTime lastSeenAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now(GroupService.ZONE);
        }
    }

    /** Link luôn dựng từ fbKey, không lưu link do trang gửi lên. */
    public String url() {
        return "https://www.facebook.com/groups/" + fbKey + "/";
    }
}
