package com.khohang.group;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** Mỗi lần người dùng đã đăng xong vào một nhóm. Dùng để đếm giới hạn mỗi ngày. */
@Entity
@Table(name = "group_post", indexes = {
        @Index(name = "ix_group_post_created", columnList = "created_at")
})
@Getter
@Setter
public class GroupPost {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "group_id", nullable = false)
    private Long groupId;

    @Column(name = "product_id")
    private Long productId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
