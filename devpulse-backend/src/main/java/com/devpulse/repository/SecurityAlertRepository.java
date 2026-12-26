package com.devpulse.repository;

import com.devpulse.entity.SecurityAlert;
import com.devpulse.entity.enums.SecurityAlertStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SecurityAlertRepository extends JpaRepository<SecurityAlert, Long> {

    boolean existsByDedupKey(String dedupKey);

    Optional<SecurityAlert> findFirstByDedupKeyAndStatusInAndDetectedAtAfterOrderByDetectedAtDesc(
            String dedupKey,
            Collection<SecurityAlertStatus> statuses,
            Instant cutoff
    );

    long countByStatus(SecurityAlertStatus status);

    Page<SecurityAlert> findByStatusOrderByDetectedAtDesc(SecurityAlertStatus status, Pageable pageable);

    Page<SecurityAlert> findAllByOrderByDetectedAtDesc(Pageable pageable);

    List<SecurityAlert> findTop10ByStatusOrderByDetectedAtDesc(SecurityAlertStatus status);
}
