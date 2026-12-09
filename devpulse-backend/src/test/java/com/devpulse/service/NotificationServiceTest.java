package com.devpulse.service;

import com.devpulse.dto.response.QualityGateStatusResponse;
import com.devpulse.entity.Notification;
import com.devpulse.entity.Project;
import com.devpulse.entity.ProjectMember;
import com.devpulse.entity.PullRequest;
import com.devpulse.entity.Repository;
import com.devpulse.entity.Role;
import com.devpulse.entity.Task;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.NotificationSeverity;
import com.devpulse.entity.enums.NotificationType;
import com.devpulse.entity.enums.ProjectRole;
import com.devpulse.entity.enums.PullRequestState;
import com.devpulse.entity.enums.QualityGateStatus;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.entity.enums.TaskStatus;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.mapper.NotificationMapper;
import com.devpulse.repository.NotificationRepository;
import com.devpulse.repository.ProjectMemberRepository;
import com.devpulse.repository.TaskRepository;
import com.devpulse.repository.UserRepository;
import com.devpulse.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock private NotificationRepository notificationRepository;
    @Mock private ProjectMemberRepository projectMemberRepository;
    @Mock private TaskRepository taskRepository;
    @Mock private UserRepository userRepository;

    private NotificationService notificationService;
    private User pmUser;
    private User devUser;
    private Project project;

    @BeforeEach
    void setUp() {
        notificationService = new NotificationService(
            notificationRepository, projectMemberRepository, taskRepository, userRepository, new NotificationMapper()
        );

        Role pmRole = new Role();
        pmRole.setName(RoleName.PROJECT_MANAGER);
        Role devRole = new Role();
        devRole.setName(RoleName.DEVELOPER);

        pmUser = new User();
        pmUser.setId(1L);
        pmUser.setUsername("pm.one");
        pmUser.setFullName("PM One");
        pmUser.setEmail("pm@devpulse.io");
        pmUser.setPasswordHash("x");
        pmUser.setActive(true);
        pmUser.setRoles(Set.of(pmRole));

        devUser = new User();
        devUser.setId(2L);
        devUser.setUsername("dev.two");
        devUser.setFullName("Dev Two");
        devUser.setEmail("dev@devpulse.io");
        devUser.setPasswordHash("x");
        devUser.setActive(true);
        devUser.setRoles(Set.of(devRole));

        project = new Project();
        project.setId(10L);
        project.setProjectKey("DPC");
        project.setName("DevPulse Core");
        project.setOwner(pmUser);

        CustomUserDetails details = new CustomUserDetails(devUser);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void notifyTaskAssigned_ShouldCreateNotificationAndPreventDuplicateWithinWindow() {
        Task task = new Task();
        task.setId(55L);
        task.setProject(project);
        task.setAssignee(devUser);
        task.setTitle("Implement Burndown");

        when(notificationRepository.existsByUserIdAndDedupKeyAndCreatedAtAfter(eq(2L), anyString(), any(Instant.class)))
            .thenReturn(false)
            .thenReturn(true);

        notificationService.notifyTaskAssigned(task, pmUser);
        notificationService.notifyTaskAssigned(task, pmUser);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        assertEquals(NotificationType.TASK_ASSIGNED, captor.getValue().getType());
        assertEquals(2L, captor.getValue().getUser().getId());
        assertFalse(captor.getValue().isRead());
    }

    @Test
    void notifyPullRequestReviewRequired_ShouldNotifyReviewersExcludingAuthorAndPreventDuplicates() {
        Repository repo = new Repository();
        repo.setId(77L);
        repo.setFullName("devpulse/api");
        repo.setProject(project);

        PullRequest pr = new PullRequest();
        pr.setId(33L);
        pr.setPrNumber(19);
        pr.setTitle("Harden RBAC filters");
        pr.setState(PullRequestState.OPEN);
        pr.setRepository(repo);
        pr.setAuthor(devUser);

        ProjectMember devMember = new ProjectMember();
        devMember.setProject(project);
        devMember.setUser(devUser);
        devMember.setProjectRole(ProjectRole.DEVELOPER);

        when(projectMemberRepository.findByProjectIdIn(List.of(10L))).thenReturn(List.of(devMember));
        when(notificationRepository.existsByUserIdAndDedupKey(eq(1L), anyString()))
            .thenReturn(false)
            .thenReturn(true);

        notificationService.notifyPullRequestReviewRequired(pr);
        notificationService.notifyPullRequestReviewRequired(pr);

        verify(notificationRepository, times(1)).save(argThat(n ->
            n.getType() == NotificationType.PR_REVIEW_REQUIRED
                && n.getUser().getId().equals(1L)
                && n.getSeverity() == NotificationSeverity.WARNING
        ));
    }

    @Test
    void scanAndNotifyOverdueTasks_ShouldNotifyProjectManagersOnlyOncePerDay() {
        Task overdue = new Task();
        overdue.setId(88L);
        overdue.setProject(project);
        overdue.setAssignee(devUser);
        overdue.setTitle("Finish Flyway V10");
        overdue.setStatus(TaskStatus.IN_PROGRESS);
        overdue.setDueDate(LocalDate.now().minusDays(2));

        ProjectMember pmMember = new ProjectMember();
        pmMember.setProject(project);
        pmMember.setUser(pmUser);
        pmMember.setProjectRole(ProjectRole.OWNER);

        when(taskRepository.findOverdueTasksWithProject(any(LocalDate.class))).thenReturn(List.of(overdue));
        when(projectMemberRepository.findByProjectIdIn(List.of(10L))).thenReturn(List.of(pmMember));
        when(notificationRepository.existsByUserIdAndDedupKey(eq(1L), anyString()))
            .thenReturn(false)
            .thenReturn(true);

        int firstRun = notificationService.scanAndNotifyOverdueTasks();
        int secondRun = notificationService.scanAndNotifyOverdueTasks();

        assertEquals(1, firstRun);
        assertEquals(0, secondRun);
        verify(notificationRepository, times(1)).save(argThat(n ->
            n.getType() == NotificationType.TASK_OVERDUE && n.getUser().getId().equals(1L)
        ));
    }

    @Test
    void notifyQualityGateFailed_ShouldSendCriticalNotificationsWhenFailed() {
        QualityGateStatusResponse failedGate = new QualityGateStatusResponse(
            10L, "DevPulse Core", QualityGateStatus.FAILED, Instant.now(),
            0, 2, 80.0, 5.0, 300, true,
            List.of(new QualityGateStatusResponse.CriterionEvaluation(
                "MAX_HIGH", "Max High Issues", "<= 2", "5", QualityGateStatus.FAILED, "SONARQUBE",
                "Open high issues (5) exceed max allowed (2)"
            ))
        );

        when(projectMemberRepository.findByProjectIdIn(List.of(10L))).thenReturn(List.of());
        when(notificationRepository.existsByUserIdAndDedupKeyAndCreatedAtAfter(eq(1L), anyString(), any(Instant.class)))
            .thenReturn(false);

        notificationService.notifyQualityGateFailed(project, failedGate);

        verify(notificationRepository, times(1)).save(argThat(n ->
            n.getType() == NotificationType.QUALITY_GATE_FAILED
                && n.getSeverity() == NotificationSeverity.CRITICAL
                && n.getMessage().contains("Open high issues (5)")
        ));
    }

    @Test
    void markAsReadAndDismiss_ShouldEnforceOwnership() {
        when(notificationRepository.findByIdAndUserId(999L, 2L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> notificationService.markAsRead(999L));
        assertThrows(ResourceNotFoundException.class, () -> notificationService.dismissNotification(999L));
    }
}
