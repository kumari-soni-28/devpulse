package com.devpulse.repository;

import com.devpulse.entity.Sprint;
import com.devpulse.entity.enums.SprintStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SprintRepository extends JpaRepository<Sprint, Long> {

    @EntityGraph(attributePaths = {"project", "createdBy"})
    @Query("SELECT s FROM Sprint s WHERE s.id = :id")
    Optional<Sprint> findByIdWithProject(@Param("id") Long id);

    @EntityGraph(attributePaths = {"project", "createdBy"})
    List<Sprint> findByProjectIdOrderByStartDateDescIdDesc(Long projectId);

    @EntityGraph(attributePaths = {"project", "createdBy"})
    List<Sprint> findByProjectIdInOrderByStartDateDescIdDesc(Collection<Long> projectIds);

    @EntityGraph(attributePaths = {"project", "createdBy"})
    @Query("SELECT s FROM Sprint s ORDER BY s.startDate DESC, s.id DESC")
    List<Sprint> findAllWithProjectOrderByStartDateDesc();

    boolean existsByProjectIdAndStatus(Long projectId, SprintStatus status);

    boolean existsByProjectIdAndStatusAndIdNot(Long projectId, SprintStatus status, Long id);
}
