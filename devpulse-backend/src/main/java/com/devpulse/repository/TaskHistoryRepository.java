package com.devpulse.repository;

import com.devpulse.entity.TaskHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface TaskHistoryRepository extends JpaRepository<TaskHistory, Long> {
    List<TaskHistory> findByTaskIdInOrderByRecordedAtAscIdAsc(Collection<Long> taskIds);
    List<TaskHistory> findByTaskIdOrderByRecordedAtAscIdAsc(Long taskId);
    List<TaskHistory> findBySprintIdOrderByRecordedAtAscIdAsc(Long sprintId);
}
