package com.devpulse.service;

import com.devpulse.dto.request.IssueAssignRequest;
import com.devpulse.dto.request.IssueCreateRequest;
import com.devpulse.dto.request.IssuePriorityUpdateRequest;
import com.devpulse.dto.request.IssueStatusUpdateRequest;
import com.devpulse.dto.response.IssueHistoryResponse;
import com.devpulse.dto.response.IssueResponse;
import com.devpulse.entity.Issue;
import com.devpulse.entity.IssueHistory;
import com.devpulse.entity.Project;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.*;
import com.devpulse.mapper.IssueMapper;
import com.devpulse.repository.IssueHistoryRepository;
import com.devpulse.repository.IssueRepository;
import com.devpulse.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IssueServiceTest {

    @Mock
    private IssueRepository issueRepository;
    @Mock
    private IssueHistoryRepository issueHistoryRepository;
    @Mock
    private ProjectService projectService;
    @Mock
    private RepositoryService repositoryService;
    @Mock
    private UserService userService;
    @Mock
    private ActivityLogService activityLogService;

    private IssueService issueService;
    private User reporter;
    private User developer;
    private Project project;

    @BeforeEach
    void setUp() {
        issueService = new IssueService(
            issueRepository, issueHistoryRepository, projectService, repositoryService, userService, new IssueMapper(), activityLogService
        );

        Role pmRole = new Role(RoleName.PROJECT_MANAGER, "PM");
        reporter = new User();
        reporter.setId(1L);
        reporter.setUsername("lead.pm");
        reporter.setEmail("lead@devpulse.io");
        reporter.setFullName("Lead PM");
        reporter.setPasswordHash("hashed");
        reporter.setActive(true);
        reporter.setRoles(Set.of(pmRole));

        developer = new User();
        developer.setId(2L);
        developer.setUsername("dev.sam");
        developer.setEmail("sam@devpulse.io");
        developer.setFullName("Sam Dev");

        project = new Project();
        project.setId(10L);
        project.setProjectKey("DP");
        project.setName("DevPulse");

        CustomUserDetails principal = new CustomUserDetails(reporter);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createIssue_ShouldGenerateIssueKeyRecordHistoryAndComputeOverdue() {
        IssueCreateRequest request = new IssueCreateRequest(
            10L, null, 2L, "NullPointer in AuthFilter", "Fails on blank header",
            IssueType.BUG, Priority.HIGH, Severity.MAJOR, LocalDate.now().minusDays(2)
        );

        when(projectService.findProjectOrThrow(10L)).thenReturn(project);
        when(userService.findUserOrThrow(1L)).thenReturn(reporter);
        when(userService.findUserOrThrow(2L)).thenReturn(developer);
        when(issueRepository.countByProjectId(10L)).thenReturn(4L);
        when(issueRepository.existsByIssueKeyIgnoreCase("DP-5")).thenReturn(false);
        when(issueRepository.save(any(Issue.class))).thenAnswer(inv -> {
            Issue i = inv.getArgument(0);
            i.setId(55L);
            i.setCreatedAt(Instant.now().minus(5, ChronoUnit.DAYS));
            return i;
        });

        IssueResponse response = issueService.createIssue(request);

        assertEquals("DP-5", response.issueKey());
        assertEquals(IssueStatus.OPEN, response.status());
        assertEquals("dev.sam", response.assigneeUsername());
        assertTrue(response.overdue());
        assertEquals(5L, response.ageDays());
        verify(issueHistoryRepository, times(2)).save(any(IssueHistory.class));
    }

    @Test
    void updateIssueStatus_ShouldTrackResolutionHoursAndClearWhenReopened() {
        Issue issue = new Issue();
        issue.setId(55L);
        issue.setProject(project);
        issue.setReporter(reporter);
        issue.setIssueKey("DP-5");
        issue.setTitle("Bug");
        issue.setStatus(IssueStatus.IN_PROGRESS);
        issue.setPriority(Priority.HIGH);
        issue.setSeverity(Severity.MAJOR);
        issue.setIssueType(IssueType.BUG);
        issue.setCreatedAt(Instant.now().minus(10, ChronoUnit.HOURS));

        when(issueRepository.findById(55L)).thenReturn(Optional.of(issue));
        when(userService.findUserOrThrow(1L)).thenReturn(reporter);
        when(issueRepository.save(any(Issue.class))).thenAnswer(inv -> inv.getArgument(0));

        IssueResponse resolved = issueService.updateIssueStatus(
            55L, new IssueStatusUpdateRequest(IssueStatus.RESOLVED, "Fixed null guard")
        );

        assertEquals(IssueStatus.RESOLVED, resolved.status());
        assertNotNull(resolved.resolvedAt());
        assertNotNull(resolved.resolutionHours());
        assertTrue(resolved.resolutionHours() >= 9.5);
        assertFalse(resolved.overdue());
        assertEquals("lead.pm", resolved.resolvedByUsername());
        assertEquals("Fixed null guard", resolved.resolutionNotes());

        IssueResponse reopened = issueService.updateIssueStatus(
            55L, new IssueStatusUpdateRequest(IssueStatus.REOPENED, null)
        );
        assertNull(reopened.resolvedAt());
        assertNull(reopened.resolvedById());
        assertNull(reopened.resolutionHours());
    }

    @Test
    void assignPriorityAndHistory_ShouldReturnTimeline() {
        Issue issue = new Issue();
        issue.setId(55L);
        issue.setProject(project);
        issue.setReporter(reporter);
        issue.setIssueKey("DP-5");
        issue.setTitle("Bug");
        issue.setStatus(IssueStatus.OPEN);
        issue.setPriority(Priority.LOW);
        issue.setSeverity(Severity.MINOR);
        issue.setIssueType(IssueType.BUG);

        IssueHistory h = new IssueHistory();
        h.setId(1L);
        h.setIssue(issue);
        h.setChangedBy(reporter);
        h.setEventType("ASSIGNED");
        h.setFieldName("assignee");
        h.setFromValue("Unassigned");
        h.setToValue("dev.sam");

        when(issueRepository.findById(55L)).thenReturn(Optional.of(issue));
        when(userService.findUserOrThrow(2L)).thenReturn(developer);
        when(userService.findUserOrThrow(1L)).thenReturn(reporter);
        when(issueRepository.save(any(Issue.class))).thenAnswer(inv -> inv.getArgument(0));
        when(issueHistoryRepository.findByIssueIdOrderByCreatedAtDesc(55L)).thenReturn(List.of(h));

        IssueResponse assigned = issueService.assignIssue(55L, new IssueAssignRequest(2L));
        assertEquals(2L, assigned.assigneeId());

        IssueResponse reprioritized = issueService.updateIssuePriority(55L, new IssuePriorityUpdateRequest(Priority.CRITICAL));
        assertEquals(Priority.CRITICAL, reprioritized.priority());

        List<IssueHistoryResponse> timeline = issueService.getIssueHistory(55L);
        assertEquals(1, timeline.size());
        assertEquals("ASSIGNED", timeline.get(0).eventType());
        assertEquals("dev.sam", timeline.get(0).toValue());
    }
}
