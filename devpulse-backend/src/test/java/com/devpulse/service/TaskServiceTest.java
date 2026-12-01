package com.devpulse.service;

import com.devpulse.dto.request.TaskAssignRequest;
import com.devpulse.dto.request.TaskCreateRequest;
import com.devpulse.dto.request.TaskDeadlineUpdateRequest;
import com.devpulse.dto.request.TaskStatusUpdateRequest;
import com.devpulse.dto.response.TaskResponse;
import com.devpulse.entity.Project;
import com.devpulse.entity.Role;
import com.devpulse.entity.Task;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.Priority;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.mapper.TaskMapper;
import com.devpulse.repository.TaskRepository;
import com.devpulse.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    @Mock
    private TaskRepository taskRepository;
    @Mock
    private ProjectService projectService;
    @Mock
    private IssueService issueService;
    @Mock
    private UserService userService;
    @Mock
    private ActivityLogService activityLogService;

    private TaskService taskService;
    private User actor;
    private User assignee;
    private Project project;

    @BeforeEach
    void setUp() {
        taskService = new TaskService(
            taskRepository, projectService, issueService, userService, new TaskMapper(), activityLogService
        );

        actor = new User();
        actor.setId(1L);
        actor.setUsername("pm.user");
        actor.setEmail("pm@devpulse.io");
        actor.setFullName("PM");
        actor.setPasswordHash("hashed");
        actor.setActive(true);
        actor.setRoles(Set.of(new Role(RoleName.PROJECT_MANAGER, "PM")));

        assignee = new User();
        assignee.setId(2L);
        assignee.setUsername("dev.kim");
        assignee.setFullName("Kim");

        project = new Project();
        project.setId(10L);
        project.setProjectKey("DP");

        CustomUserDetails principal = new CustomUserDetails(actor);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createAndCompleteTask_ShouldTrackDeadlineAndCompletionTimestamp() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        TaskCreateRequest request = new TaskCreateRequest(
            10L, null, 2L, "Configure Flyway migrations", "Add indexes", Priority.HIGH, 4, yesterday
        );

        when(projectService.findProjectOrThrow(10L)).thenReturn(project);
        when(userService.findUserOrThrow(1L)).thenReturn(actor);
        when(userService.findUserOrThrow(2L)).thenReturn(assignee);
        when(taskRepository.save(any(Task.class))).thenAnswer(inv -> {
            Task t = inv.getArgument(0);
            t.setId(300L);
            return t;
        });

        TaskResponse created = taskService.createTask(request);
        assertTrue(created.overdue());
        assertEquals(TaskStatus.TODO, created.status());

        Task persisted = new Task();
        persisted.setId(300L);
        persisted.setProject(project);
        persisted.setCreatedBy(actor);
        persisted.setAssignee(assignee);
        persisted.setTitle("Configure Flyway migrations");
        persisted.setStatus(TaskStatus.TODO);
        persisted.setPriority(Priority.HIGH);
        persisted.setDueDate(yesterday);

        when(taskRepository.findById(300L)).thenReturn(Optional.of(persisted));

        TaskResponse reassigned = taskService.assignTask(300L, new TaskAssignRequest(2L));
        assertEquals(2L, reassigned.assigneeId());

        TaskResponse deadlineMoved = taskService.updateTaskDeadline(300L, new TaskDeadlineUpdateRequest(LocalDate.now().plusDays(5)));
        assertFalse(deadlineMoved.overdue());

        TaskResponse completed = taskService.updateTaskStatus(300L, new TaskStatusUpdateRequest(TaskStatus.DONE, 5));
        assertEquals(TaskStatus.DONE, completed.status());
        assertEquals(5, completed.loggedHours());
        assertNotNull(completed.completedAt());
    }
}
