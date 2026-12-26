package com.devpulse.service;

import com.devpulse.dto.request.RepositoryRequest;
import com.devpulse.dto.request.RepositoryUpdateRequest;
import com.devpulse.dto.response.RepositoryResponse;
import com.devpulse.entity.Commit;
import com.devpulse.entity.Project;
import com.devpulse.entity.PullRequest;
import com.devpulse.entity.Repository;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.*;
import com.devpulse.exception.DuplicateResourceException;
import com.devpulse.exception.ExternalIntegrationException;
import com.devpulse.exception.GitHubPartialSyncException;
import com.devpulse.exception.GitHubRateLimitException;
import com.devpulse.exception.TooManyRequestsException;
import com.devpulse.integration.GitHubIntegrationClient;
import com.devpulse.integration.GitHubSyncCursor;
import com.devpulse.integration.GitHubSyncSnapshot;
import com.devpulse.mapper.IssueMapper;
import com.devpulse.mapper.RepositoryMapper;
import com.devpulse.repository.*;
import com.devpulse.security.CustomUserDetails;
import com.devpulse.security.TokenEncryptionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RepositoryServiceTest {

        @Mock
        private RepositoryEntityRepository repositoryEntityRepository;
        @Mock
        private CommitRepository commitRepository;
        @Mock
        private PullRequestRepository pullRequestRepository;
        @Mock
        private IssueRepository issueRepository;
        @Mock
        private UserRepository userRepository;
        @Mock
        private GitHubConnectionRepository gitHubConnectionRepository;
        @Mock
        private TokenEncryptionService tokenEncryptionService;
        @Mock
        private ProjectService projectService;
        @Mock
        private UserService userService;
        @Mock
        private GitHubIntegrationClient gitHubIntegrationClient;
        @Mock
        private ActivityLogService activityLogService;

        private RepositoryService repositoryService;
        private User actor;
        private Project project;

        @BeforeEach
        void setUp() {
                repositoryService = new RepositoryService(
                                repositoryEntityRepository,
                                commitRepository,
                                pullRequestRepository,
                                issueRepository,
                                userRepository,
                                gitHubConnectionRepository,
                                tokenEncryptionService,
                                projectService,
                                userService,
                                gitHubIntegrationClient,
                                new RepositoryMapper(),
                                new IssueMapper(),
                                activityLogService);

                actor = new User();
                actor.setId(1L);
                actor.setUsername("pm.user");
                actor.setEmail("pm@devpulse.io");
                actor.setFullName("PM User");
                actor.setPasswordHash("hashed");
                actor.setActive(true);
                actor.setRoles(Set.of(new Role(RoleName.PROJECT_MANAGER, "PM")));

                project = new Project();
                project.setId(10L);
                project.setProjectKey("DP");
                project.setName("DevPulse");

                CustomUserDetails principal = new CustomUserDetails(actor);
                SecurityContextHolder.getContext().setAuthentication(
                                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        }

        @AfterEach
        void tearDown() {
                SecurityContextHolder.clearContext();
        }

        @Test
        void addRepository_ShouldSaveAndReturnResponse() {
                RepositoryRequest request = new RepositoryRequest(
                                10L, "devpulse-api", "devpulse-org/devpulse-api",
                                GitProvider.GITHUB, "https://github.com/devpulse-org/devpulse-api",
                                "main", "Java", "Main API repo", false);

                when(projectService.findProjectOrThrow(10L)).thenReturn(project);
                when(repositoryEntityRepository.existsByRepoUrlIgnoreCase(request.repoUrl())).thenReturn(false);
                when(repositoryEntityRepository.existsByProjectIdAndFullNameIgnoreCase(10L, request.fullName()))
                                .thenReturn(false);
                when(repositoryEntityRepository.save(any(Repository.class))).thenAnswer(inv -> {
                        Repository r = inv.getArgument(0);
                        r.setId(77L);
                        return r;
                });
                when(userService.findUserOrThrow(1L)).thenReturn(actor);

                RepositoryResponse response = repositoryService.addRepository(request);

                assertEquals(77L, response.id());
                assertEquals(SyncStatus.PENDING, response.syncStatus());
                assertEquals("devpulse-org/devpulse-api", response.fullName());
                assertEquals("devpulse-org", response.githubOwner());
        }

        @Test
        void addRepository_ShouldRejectDuplicateUrl() {
                RepositoryRequest request = new RepositoryRequest(
                                10L, "devpulse-api", "devpulse-org/devpulse-api",
                                GitProvider.GITHUB, "https://github.com/devpulse-org/devpulse-api",
                                "main", "Java", null, false);
                when(projectService.findProjectOrThrow(10L)).thenReturn(project);
                when(repositoryEntityRepository.existsByRepoUrlIgnoreCase(request.repoUrl())).thenReturn(true);

                assertThrows(DuplicateResourceException.class, () -> repositoryService.addRepository(request));
        }

        @Test
        void updateRepository_ShouldUpdateMetadata() {
                Repository existing = new Repository();
                existing.setId(77L);
                existing.setProject(project);
                existing.setName("old");
                existing.setFullName("org/old");
                existing.setRepoUrl("https://github.com/org/old");
                existing.setProvider(GitProvider.GITHUB);
                existing.setDefaultBranch("master");

                when(repositoryEntityRepository.findById(77L)).thenReturn(Optional.of(existing));
                when(repositoryEntityRepository.save(any(Repository.class))).thenAnswer(inv -> inv.getArgument(0));
                when(userService.findUserOrThrow(1L)).thenReturn(actor);

                RepositoryResponse updated = repositoryService.updateRepository(
                                77L, new RepositoryUpdateRequest("new-name", "main", "Java 17", "Updated desc", true));

                assertEquals("new-name", updated.name());
                assertEquals("main", updated.defaultBranch());
                assertTrue(updated.isPrivate());
        }

        @Test
        void syncRepository_ShouldImportCommitsPullRequestsAndIssues() {
                Repository repo = new Repository();
                repo.setId(77L);
                repo.setProject(project);
                repo.setName("devpulse-api");
                repo.setFullName("devpulse-org/devpulse-api");
                repo.setRepoUrl("https://github.com/devpulse-org/devpulse-api");
                repo.setProvider(GitProvider.GITHUB);
                repo.setDefaultBranch("main");

                GitHubSyncSnapshot snapshot = new GitHubSyncSnapshot(
                                "devpulse-org",
                                "main",
                                "Java",
                                "Synced description",
                                false,
                                42,
                                7,
                                3,
                                2,
                                List.of("main", "develop"),
                                List.of(new GitHubSyncSnapshot.GitHubCommitData(
                                                "abc123def", "feat: add jwt auth", "Alice", "alice@devpulse.io",
                                                "alice-gh", Instant.now(), 135,
                                                24, 4)),
                                List.of(new GitHubSyncSnapshot.GitHubPullRequestData(
                                                12, "Add Security Config", "Implements JWT filter",
                                                PullRequestState.MERGED,
                                                "feat/jwt", "main", "alice-gh", Instant.now(), Instant.now(),
                                                Instant.now().minusSeconds(7200),
                                                210, 45, 6)),
                                List.of(new GitHubSyncSnapshot.GitHubIssueData(
                                                5, "Fix NPE on startup", "Stack trace", IssueStatus.OPEN,
                                                "https://github.com/devpulse-org/devpulse-api/issues/5", "alice-gh",
                                                null,
                                                List.of("bug", "high"), null)),
                                new GitHubSyncSnapshot.GitHubRateLimitInfo(5000, 4990,
                                                Instant.now().plusSeconds(3600)));

        when(repositoryEntityRepository.findById(77L)).thenReturn(Optional.of(repo));
        when(repositoryEntityRepository.acquireSyncLock(eq(77L), any(), any(), any())).thenReturn(1);
        when(repositoryEntityRepository.save(any(Repository.class))).thenAnswer(inv -> inv.getArgument(0));
        when(gitHubConnectionRepository.findByUserId(1L)).thenReturn(Optional.empty());
        when(gitHubIntegrationClient.fetchRepositorySnapshot(eq("devpulse-org/devpulse-api"), isNull(), any(GitHubSyncCursor.class), any()))
            .thenReturn(snapshot);
        when(commitRepository.findByRepositoryIdAndCommitSha(77L, "abc123def")).thenReturn(Optional.empty());
        when(commitRepository.existsByRepositoryIdAndCommitSha(77L, "abc123def")).thenReturn(false);
        when(pullRequestRepository.findByRepositoryIdAndPrNumber(77L, 12)).thenReturn(Optional.empty());
        when(issueRepository.findByRepositoryIdAndExternalIssueNumber(77L, 5)).thenReturn(Optional.empty());
        when(userRepository.findByGithubUsernameIgnoreCase("alice-gh")).thenReturn(Optional.of(actor));
        when(userService.findUserOrThrow(1L)).thenReturn(actor);

                org.mockito.ArgumentCaptor<Commit> commitCaptor = org.mockito.ArgumentCaptor.forClass(Commit.class);
                org.mockito.ArgumentCaptor<PullRequest> prCaptor = org.mockito.ArgumentCaptor
                                .forClass(PullRequest.class);

                RepositoryResponse synced = repositoryService.syncRepository(77L);

                assertEquals(SyncStatus.SYNCED, synced.syncStatus());
                assertEquals(42, synced.starsCount());
                assertEquals("devpulse-org", synced.githubOwner());
                assertNotNull(synced.lastSyncedAt());
                verify(commitRepository).save(commitCaptor.capture());
                verify(pullRequestRepository).save(prCaptor.capture());
                verify(issueRepository).save(any());

                assertEquals(135, commitCaptor.getValue().getAdditions());
                assertEquals(24, commitCaptor.getValue().getDeletions());
                assertEquals(4, commitCaptor.getValue().getChangedFiles());
                assertEquals(210, prCaptor.getValue().getAdditions());
                assertEquals(45, prCaptor.getValue().getDeletions());
                assertEquals(6, prCaptor.getValue().getReviewCommentsCount());
        }

        @Test
        void syncRepository_ShouldPersistFailedStatusInCommittedTxWhenGitHubFails() {
                Repository repo = new Repository();
                repo.setId(77L);
                repo.setProject(project);
                repo.setName("devpulse-api");
                repo.setFullName("devpulse-org/devpulse-api");
                repo.setRepoUrl("https://github.com/devpulse-org/devpulse-api");
                repo.setProvider(GitProvider.GITHUB);
                repo.setDefaultBranch("main");

                org.springframework.transaction.PlatformTransactionManager txManager = mock(
                                org.springframework.transaction.PlatformTransactionManager.class);
                org.springframework.transaction.TransactionStatus txStatus = new org.springframework.transaction.support.SimpleTransactionStatus();
                when(txManager.getTransaction(any())).thenReturn(txStatus);

                RepositoryService txRepoService = new RepositoryService(
                                repositoryEntityRepository, commitRepository, pullRequestRepository, issueRepository,
                                userRepository, gitHubConnectionRepository, tokenEncryptionService, projectService,
                                userService,
                                gitHubIntegrationClient, new RepositoryMapper(), new IssueMapper(), activityLogService,
                                txManager);

        when(repositoryEntityRepository.findById(77L)).thenReturn(Optional.of(repo));
        when(repositoryEntityRepository.acquireSyncLock(eq(77L), any(), any(), any())).thenReturn(1);
        when(repositoryEntityRepository.save(any(Repository.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userService.findUserOrThrow(1L)).thenReturn(actor);
        when(gitHubConnectionRepository.findByUserId(1L)).thenReturn(Optional.empty());
        when(gitHubIntegrationClient.fetchRepositorySnapshot(eq("devpulse-org/devpulse-api"), isNull(), any(GitHubSyncCursor.class), any()))
            .thenThrow(new com.devpulse.exception.ExternalIntegrationException("GitHub unavailable"));

        assertThrows(com.devpulse.exception.ExternalIntegrationException.class, () -> txRepoService.syncRepository(77L));
        assertEquals(SyncStatus.FAILED, repo.getSyncStatus());
        assertEquals("GitHub unavailable", repo.getSyncError());
        assertNull(repo.getSyncLockedUntil());
        verify(txManager, times(2)).commit(txStatus);
        verify(txManager, never()).rollback(txStatus);
    }

        @Test
        void syncRepository_ShouldRedactSensitiveTokensInSyncErrorAndIsolateCallerToken() {
                Repository repo = new Repository();
                repo.setId(88L);
                repo.setProject(project);
                repo.setName("private-repo");
                repo.setFullName("devpulse-org/private-repo");
                repo.setRepoUrl("https://github.com/devpulse-org/private-repo");
                repo.setProvider(GitProvider.GITHUB);
                repo.setDefaultBranch("main");

        when(repositoryEntityRepository.findById(88L)).thenReturn(Optional.of(repo));
        when(repositoryEntityRepository.acquireSyncLock(eq(88L), any(), any(), any())).thenReturn(1);
        when(repositoryEntityRepository.save(any(Repository.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userService.findUserOrThrow(1L)).thenReturn(actor);
        when(gitHubConnectionRepository.findByUserId(1L)).thenReturn(Optional.empty());
        when(gitHubIntegrationClient.fetchRepositorySnapshot(eq("devpulse-org/private-repo"), isNull(), any(GitHubSyncCursor.class), any()))
            .thenThrow(new com.devpulse.exception.ExternalIntegrationException(
                "GitHub error with Bearer abc.def.ghi and ghp_superSecretToken123"
            ));

                assertThrows(com.devpulse.exception.ExternalIntegrationException.class,
                                () -> repositoryService.syncRepository(88L));
                assertEquals(SyncStatus.FAILED, repo.getSyncStatus());
                assertNotNull(repo.getSyncError());
                assertFalse(repo.getSyncError().contains("abc.def.ghi"));
                assertFalse(repo.getSyncError().contains("ghp_superSecretToken123"));
                verify(gitHubConnectionRepository, times(1)).findByUserId(1L);
                verify(gitHubConnectionRepository, never()).findByUserId(argThat(id -> !id.equals(1L)));
        }

        @Test
        void syncRepositoryScheduled_ShouldIgnoreInactiveOwnerGitHubToken() {
                User inactiveOwner = new User();
                inactiveOwner.setId(99L);
                inactiveOwner.setUsername("former.owner");
                inactiveOwner.setActive(false);
                project.setOwner(inactiveOwner);

                Repository repo = new Repository();
                repo.setId(89L);
                repo.setProject(project);
                repo.setName("public-repo");
                repo.setFullName("devpulse-org/public-repo");
                repo.setRepoUrl("https://github.com/devpulse-org/public-repo");
                repo.setProvider(GitProvider.GITHUB);
                repo.setDefaultBranch("main");
                repo.setSyncStatus(SyncStatus.FAILED);
                repo.setSyncError("Previous failure");

                GitHubSyncSnapshot snapshot = new GitHubSyncSnapshot(
                                "devpulse-org", "main", "Java", "Repo", false, 5, 1, 0,
                                List.of(), List.of(), List.of(), null);

        when(repositoryEntityRepository.findById(89L)).thenReturn(Optional.of(repo));
        when(repositoryEntityRepository.acquireSyncLock(eq(89L), any(), any(), any())).thenReturn(1);
        when(repositoryEntityRepository.save(any(Repository.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userService.findUserOrThrow(99L)).thenReturn(inactiveOwner);
        when(gitHubIntegrationClient.fetchRepositorySnapshot(eq("devpulse-org/public-repo"), isNull(), any(GitHubSyncCursor.class), any()))
            .thenReturn(snapshot);

                repositoryService.syncRepositoryScheduled(89L);

                verify(gitHubConnectionRepository, never()).findByUserId(99L);
                assertEquals(SyncStatus.SYNCED, repo.getSyncStatus());
                assertNull(repo.getSyncError());
        }

        @Test
        void addRepository_ShouldRejectBareUsernameWithoutRepositorySegment() {
                RepositoryRequest badRequest = new RepositoryRequest(
                                10L, "kumari-soni-28", "kumari-soni-28",
                                GitProvider.GITHUB, "https://github.com/kumari-soni-28",
                                "main", "Java", null, false);
                when(projectService.findProjectOrThrow(10L)).thenReturn(project);

                assertThrows(com.devpulse.exception.BadRequestException.class,
                                () -> repositoryService.addRepository(badRequest));
                verify(projectService).verifyProjectManagementAccess(project);
        }

    @Test
    void syncRepository_ShouldRejectOverlappingSyncAndScheduledShouldSkipLocked() {
        Repository repo = new Repository();
        repo.setId(90L);
        repo.setProject(project);
        repo.setFullName("org/locked");
        repo.setSyncStatus(SyncStatus.SYNCING);
        repo.setSyncLockedUntil(Instant.now().plusSeconds(120));

        when(repositoryEntityRepository.findById(90L)).thenReturn(Optional.of(repo));
        when(userService.findUserOrThrow(1L)).thenReturn(actor);
        when(gitHubConnectionRepository.findByUserId(1L)).thenReturn(Optional.empty());
        when(repositoryEntityRepository.acquireSyncLock(eq(90L), any(), any(), any())).thenReturn(0);

        assertThrows(DuplicateResourceException.class, () -> repositoryService.syncRepository(90L));
        repositoryService.syncRepositoryScheduled(90L);
        verify(gitHubIntegrationClient, never()).fetchRepositorySnapshot(any(), any(), any(), any());
    }

    @Test
    void syncRepository_ShouldEnforceCooldownBeforeCallingGitHubAndPreservePreviousData() {
        Instant existingSyncedAt = Instant.now().minusSeconds(3600);
        Instant cooldownUntil = Instant.now().plusSeconds(900);
        Repository repo = new Repository();
        repo.setId(91L);
        repo.setProject(project);
        repo.setFullName("Kartik-Yadav0001/metro-route-finder");
        repo.setSyncStatus(SyncStatus.FAILED);
        repo.setLastSyncedAt(existingSyncedAt);
        repo.setNextRetryAt(cooldownUntil);

        when(repositoryEntityRepository.findById(91L)).thenReturn(Optional.of(repo));
        when(userService.findUserOrThrow(1L)).thenReturn(actor);
        when(gitHubConnectionRepository.findByUserId(1L)).thenReturn(Optional.empty());
        when(repositoryEntityRepository.save(any(Repository.class))).thenAnswer(inv -> inv.getArgument(0));

        TooManyRequestsException ex = assertThrows(TooManyRequestsException.class, () -> repositoryService.syncRepository(91L));
        assertEquals(cooldownUntil, ex.getRetryAfterAt());
        assertEquals(existingSyncedAt, repo.getLastSyncedAt());
        verify(gitHubIntegrationClient, never()).fetchRepositorySnapshot(any(), any(), any(), any());
    }

    @Test
    void syncRepository_ShouldPersistOnlyCompletedStageCursorsOnPartialFailure() {
        Instant prevSyncAt = Instant.now().minusSeconds(7200);
        Instant prevIssueCursor = Instant.now().minusSeconds(86400);
        Instant newCommitAt = Instant.now().minusSeconds(300);
        Instant retryAt = Instant.now().plusSeconds(600);

        Repository repo = new Repository();
        repo.setId(92L);
        repo.setProject(project);
        repo.setName("metro-route-finder");
        repo.setFullName("Kartik-Yadav0001/metro-route-finder");
        repo.setDefaultBranch("main");
        repo.setSyncStatus(SyncStatus.SYNCED);
        repo.setLastSyncedAt(prevSyncAt);
        repo.setLastIssueSyncedAt(prevIssueCursor);

        GitHubSyncSnapshot partialSnap = new GitHubSyncSnapshot(
            "Kartik-Yadav0001", "main", "Java", "Metro finder", false, 5, 1, 2,
            1, List.of("main"),
            List.of(new GitHubSyncSnapshot.GitHubCommitData(
                "c1", "feat: add dijkstra route", "Kartik", "k@dev.io", "Kartik-Yadav0001", newCommitAt, 40, 5, 2
            )),
            List.of(),
            List.of(),
            new GitHubSyncSnapshot.GitHubRateLimitInfo(60, 0, retryAt),
            new GitHubSyncSnapshot.StageSyncOutcome(true, true, true, false, false, newCommitAt, null, null)
        );

        when(repositoryEntityRepository.findById(92L)).thenReturn(Optional.of(repo));
        when(repositoryEntityRepository.acquireSyncLock(eq(92L), any(), any(), any())).thenReturn(1);
        when(repositoryEntityRepository.save(any(Repository.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userService.findUserOrThrow(1L)).thenReturn(actor);
        when(gitHubConnectionRepository.findByUserId(1L)).thenReturn(Optional.empty());
        when(gitHubIntegrationClient.fetchRepositorySnapshot(eq("Kartik-Yadav0001/metro-route-finder"), isNull(), any(GitHubSyncCursor.class), any()))
            .thenThrow(new GitHubPartialSyncException("GitHub API rate limit exceeded", partialSnap, retryAt, true, false, null));

        assertThrows(GitHubPartialSyncException.class, () -> repositoryService.syncRepository(92L));

        verify(commitRepository).save(any(Commit.class));
        assertEquals(newCommitAt, repo.getLastCommitSyncedAt());
        assertEquals(prevIssueCursor, repo.getLastIssueSyncedAt());
        assertEquals(prevSyncAt, repo.getLastSyncedAt());
        assertEquals(SyncStatus.FAILED, repo.getSyncStatus());
        assertEquals(retryAt, repo.getNextRetryAt());
        assertEquals(0, repo.getRateLimitRemaining());
        assertNull(repo.getSyncLockedUntil());
    }
}
