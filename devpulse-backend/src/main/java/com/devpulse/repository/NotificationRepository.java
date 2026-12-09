package com.devpulse.repository;

import com.devpulse.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.Nullable;

import java.time.Instant;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long>, JpaSpecificationExecutor<Notification> {

    @Override
    @EntityGraph(attributePaths = {"user", "project"})
    Page<Notification> findAll(@Nullable Specification<Notification> spec, Pageable pageable);

    long countByUserIdAndDismissedFalseAndIsReadFalse(Long userId);

    boolean existsByUserIdAndDedupKey(Long userId, String dedupKey);

    boolean existsByUserIdAndDedupKeyAndCreatedAtAfter(Long userId, String dedupKey, Instant createdAfter);

    @EntityGraph(attributePaths = {"user", "project"})
    Optional<Notification> findByIdAndUserId(Long id, Long userId);

    @Modifying
    @Query("UPDATE Notification n SET n.isRead = true, n.readAt = :readAt WHERE n.user.id = :userId AND n.dismissed = false AND n.isRead = false")
    int markAllAsReadByUserId(@Param("userId") Long userId, @Param("readAt") Instant readAt);
}
