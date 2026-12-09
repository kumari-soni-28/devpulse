package com.devpulse.repository;

import com.devpulse.entity.AiReviewFinding;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AiReviewFindingRepository extends JpaRepository<AiReviewFinding, Long> {

    @EntityGraph(attributePaths = {"review", "review.project", "reviewedBy"})
    Optional<AiReviewFinding> findDetailedById(Long id);
}
