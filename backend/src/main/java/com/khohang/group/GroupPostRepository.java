package com.khohang.group;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;

public interface GroupPostRepository extends JpaRepository<GroupPost, Long> {

    long countByCreatedAtGreaterThanEqual(LocalDateTime from);

    void deleteByGroupId(Long groupId);
}
