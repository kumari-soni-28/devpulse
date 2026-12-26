package com.devpulse.repository;

import com.devpulse.entity.SecurityEvent;
import com.devpulse.entity.enums.SecurityEventType;
import com.devpulse.entity.enums.SecuritySeverity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface SecurityEventRepository extends JpaRepository<SecurityEvent, Long>, JpaSpecificationExecutor<SecurityEvent> {

    boolean existsByEventTypeAndTargetResourceAndSummary(SecurityEventType eventType, String targetResource, String summary);

    long countByOccurredAtAfter(Instant cutoff);

    long countByEventTypeAndOccurredAtAfter(SecurityEventType eventType, Instant cutoff);

    long countByEventTypeInAndOccurredAtAfter(Collection<SecurityEventType> eventTypes, Instant cutoff);

    long countBySeverityInAndOccurredAtAfter(Collection<SecuritySeverity> severities, Instant cutoff);

    long countByEventTypeAndSourceIpAndOccurredAtAfter(SecurityEventType eventType, String sourceIp, Instant cutoff);

    @Query("SELECT e.occurredAt, e.eventType, e.severity FROM SecurityEvent e WHERE e.occurredAt >= :cutoff ORDER BY e.occurredAt ASC")
    List<Object[]> findTrendPointsSince(@Param("cutoff") Instant cutoff);

    @Modifying
    @Query("DELETE FROM SecurityEvent e WHERE e.occurredAt < :cutoff")
    int purgeOlderThan(@Param("cutoff") Instant cutoff);
}
