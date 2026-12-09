package com.devpulse.service;

import com.devpulse.dto.request.RepositoryRequest;
import com.devpulse.dto.request.RepositoryUpdateRequest;
import com.devpulse.dto.response.*;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.*;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.DuplicateResourceException;
import com.devpulse.exception.ExternalIntegrationException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.integration.GitHubIntegrationClient;
import com.devpulse.integration.GitHubSyncSnapshot;
import com.devpulse.mapper.IssueMapper;
import com.devpulse.mapper.RepositoryMapper;
import com.devpulse.repository.*;
import com.devpulse.security.SecurityUtils;
import com.devpulse.security.TokenEncryptionService;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;
import java.util.regex.Pattern;

@Service
public class RepositoryService {

    private static final Pattern FULL_NAME_PATTERN =
        Pattern.compile("^[a-zA-Z0-9][a-zA-Z0-9._-]*/[a-zA-Z0-9][a-zA-Z0-9._-]*$");

    private final RepositoryEntityRepository repositoryEntityRepository;
    private final CommitRepository commitRepository;
    private final PullRequestRepository pullRequestRepository;
    private final IssueRepository issueRepository;
    private final UserRepository userRepository;
    private final GitHubConnectionRepository gitHubConnectionRepository;
    private final TokenEncryptionService tokenEncryptionService;
    private final ProjectService projectService;
    private final UserService userService;
    private final GitHubIntegrationClient gitHubIntegrationClient;
    private final RepositoryMapper repositoryMapper;
    private final IssueMapper issueMapper;
    private final ActivityLogService activityLogService;
    private final TransactionTemplate requiresNewTx;
    private final NotificationService notificationService;

    public RepositoryService(
            RepositoryEntityRepository repositoryEntityRepository,
            CommitRepository commitRepository,
            PullRequestRepository pullRequestRepository,
            IssueRepository issueRepository,
            UserRepository userRepository,
            GitHubConnectionRepository gitHubConnectionRepository,
            TokenEncryptionService tokenEncryptionService,
            ProjectService projectService,
            UserService userService,
            GitHubIntegrationClient gitHubIntegrationClient,
            RepositoryMapper repositoryMapper,
            IssueMapper issueMapper,
            ActivityLogService activityLogService
    ) {
        this(repositoryEntityRepository, commitRepository, pullRequestRepository, issueRepository,
            userRepository, gitHubConnectionRepository, tokenEncryptionService, projectService, userService,
            gitHubIntegrationClient, repositoryMapper, issueMapper, activityLogService, null, null);
    }

    public RepositoryService(
            RepositoryEntityRepository repositoryEntityRepository,
            CommitRepository commitRepository,
            PullRequestRepository pullRequestRepository,
            IssueRepository issueRepository,
            UserRepository userRepository,
            GitHubConnectionRepository gitHubConnectionRepository,
            TokenEncryptionService tokenEncryptionService,
            ProjectService projectService,
            UserService userService,
            GitHubIntegrationClient gitHubIntegrationClient,
            RepositoryMapper repositoryMapper,
            IssueMapper issueMapper,
            ActivityLogService activityLogService,
            PlatformTransactionManager transactionManager
    ) {
        this(repositoryEntityRepository, commitRepository, pullRequestRepository, issueRepository,
            userRepository, gitHubConnectionRepository, tokenEncryptionService, projectService, userService,
            gitHubIntegrationClient, repositoryMapper, issueMapper, activityLogService, transactionManager, null);
    }

    @Autowired
    public RepositoryService(
            RepositoryEntityRepository repositoryEntityRepository,
            CommitRepository commitRepository,
            PullRequestRepository pullRequestRepository,
            IssueRepository issueRepository,
            UserRepository userRepository,
            GitHubConnectionRepository gitHubConnectionRepository,
            TokenEncryptionService tokenEncryptionService,
            ProjectService projectService,
            UserService userService,
            GitHubIntegrationClient gitHubIntegrationClient,
            RepositoryMapper repositoryMapper,
            IssueMapper issueMapper,
            ActivityLogService activityLogService,
            PlatformTransactionManager transactionManager,
            NotificationService notificationService
    ) {
        this.repositoryEntityRepository = repositoryEntityRepository;
        this.commitRepository = commitRepository;
        this.pullRequestRepository = pullRequestRepository;
        this.issueRepository = issueRepository;
        this.userRepository = userRepository;
        this.gitHubConnectionRepository = gitHubConnectionRepository;
        this.tokenEncryptionService = tokenEncryptionService;
        this.projectService = projectService;
        this.userService = userService;
        this.gitHubIntegrationClient = gitHubIntegrationClient;
        this.repositoryMapper = repositoryMapper;
        this.issueMapper = issueMapper;
        this.activityLogService = activityLogService;
        this.notificationService = notificationService;
        if (transactionManager != null) {
            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = template;
        } else {
            this.requiresNewTx = null;
        }
    }

    @Transactional
    public RepositoryResponse addRepository(RepositoryRequest request) {
        Project project = projectService.findProjectOrThrow(request.projectId());
        projectService.verifyProjectManagementAccess(project);

        String normalizedUrl = request.repoUrl().trim();
        String normalizedFullName = request.fullName().trim();
        if (!FULL_NAME_PATTERN.matcher(normalizedFullName).matches()) {
            throw new BadRequestException("Repository full name must follow owner/repository format (e.g. kumari-soni-28/devpulse)");
        }
        if (!normalizedUrl.matches("^https?://.+/.+")) {
            throw new BadRequestException("Repository URL must be a valid HTTP/HTTPS URL containing owner/repository");
        }

        if (repositoryEntityRepository.existsByRepoUrlIgnoreCase(normalizedUrl)) {
            throw new DuplicateResourceException("Repository with URL '" + normalizedUrl + "' is already connected");
        }
        if (repositoryEntityRepository.existsByProjectIdAndFullNameIgnoreCase(project.getId(), normalizedFullName)) {
            throw new DuplicateResourceException("Repository '" + normalizedFullName + "' is already linked to this project");
        }

        Repository repo = new Repository();
        repo.setProject(project);
        repo.setName(request.name().trim());
        repo.setFullName(normalizedFullName);
        if (normalizedFullName.contains("/")) {
            repo.setGithubOwner(normalizedFullName.substring(0, normalizedFullName.indexOf('/')));
        }
        repo.setProvider(request.provider() != null ? request.provider() : GitProvider.GITHUB);
        repo.setRepoUrl(normalizedUrl);
        repo.setDefaultBranch(StringUtils.hasText(request.defaultBranch()) ? request.defaultBranch().trim() : "main");
        repo.setPrimaryLanguage(StringUtils.hasText(request.primaryLanguage()) ? request.primaryLanguage().trim() : null);
        repo.setDescription(request.description());
        repo.setPrivate(Boolean.TRUE.equals(request.isPrivate()));
        repo.setSyncStatus(SyncStatus.PENDING);

        Repository saved = repositoryEntityRepository.save(repo);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        activityLogService.record(project, actor, "REPOSITORY", saved.getId(), "REPOSITORY_CONNECTED",
            "Connected repository " + saved.getFullName() + " to project " + project.getProjectKey(), null);

        return repositoryMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<RepositoryResponse> getRepositories(
            Long projectId,
            String language,
            SyncStatus syncStatus,
            String search,
            Pageable pageable
    ) {
        List<Long> accessibleProjectIds = null;
        if (projectId != null) {
            projectService.verifyProjectMemberAccess(projectService.findProjectOrThrow(projectId));
        } else {
            accessibleProjectIds = projectService.getAccessibleProjectIdsForCurrentUser();
            if (accessibleProjectIds != null && accessibleProjectIds.isEmpty()) {
                return PagedResponse.from(Page.empty(pageable), repositoryMapper::toResponse);
            }
        }
        final List<Long> scopedIds = accessibleProjectIds;
        Specification<Repository> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (projectId != null) {
                predicates.add(cb.equal(root.get("project").get("id"), projectId));
            } else if (scopedIds != null) {
                predicates.add(root.get("project").get("id").in(scopedIds));
            }
            if (StringUtils.hasText(language)) {
                predicates.add(cb.equal(cb.lower(root.get("primaryLanguage")), language.trim().toLowerCase()));
            }
            if (syncStatus != null) {
                predicates.add(cb.equal(root.get("syncStatus"), syncStatus));
            }
            if (StringUtils.hasText(search)) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("name")), pattern),
                    cb.like(cb.lower(root.get("fullName")), pattern),
                    cb.like(cb.lower(root.get("description")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<Repository> page = repositoryEntityRepository.findAll(spec, pageable);
        return PagedResponse.from(page, repositoryMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public RepositoryResponse getRepositoryById(Long id) {
        Repository repo = findRepositoryOrThrow(id);
        projectService.verifyProjectMemberAccess(repo.getProject());
        return repositoryMapper.toResponse(repo);
    }

    @Transactional(readOnly = true)
    public RepositoryDetailsResponse getRepositoryDetails(Long id) {
        Repository repo = findRepositoryOrThrow(id);
        projectService.verifyProjectMemberAccess(repo.getProject());
        List<Commit> commits = commitRepository.findByRepositoryId(id);
        List<PullRequest> prs = pullRequestRepository.findByRepositoryId(id);
        long openPrs = prs.stream().filter(pr -> pr.getState() == PullRequestState.OPEN || pr.getState() == PullRequestState.DRAFT).count();
        long mergedPrs = prs.stream().filter(pr -> pr.getState() == PullRequestState.MERGED).count();
        long trackedIssues = issueRepository.findByRepositoryId(id, Pageable.unpaged()).getTotalElements();

        return new RepositoryDetailsResponse(
            repositoryMapper.toResponse(repo),
            commits.size(),
            prs.size(),
            openPrs,
            mergedPrs,
            trackedIssues,
            aggregateContributors(commits, prs)
        );
    }

    @Transactional(readOnly = true)
    public List<ContributorStatsResponse> getRepositoryContributors(Long id) {
        Repository repo = findRepositoryOrThrow(id);
        projectService.verifyProjectMemberAccess(repo.getProject());
        return aggregateContributors(commitRepository.findByRepositoryId(id), pullRequestRepository.findByRepositoryId(id));
    }

    @Transactional(readOnly = true)
    public PagedResponse<IssueResponse> getRepositoryIssues(Long id, Pageable pageable) {
        Repository repo = findRepositoryOrThrow(id);
        projectService.verifyProjectMemberAccess(repo.getProject());
        return PagedResponse.from(issueRepository.findByRepositoryId(id, pageable), issueMapper::toResponse);
    }

    @Transactional
    public RepositoryResponse updateRepository(Long id, RepositoryUpdateRequest request) {
        Repository repo = findRepositoryOrThrow(id);
        projectService.verifyProjectManagementAccess(repo.getProject());
        repo.setName(request.name().trim());
        repo.setDefaultBranch(request.defaultBranch().trim());
        repo.setPrimaryLanguage(StringUtils.hasText(request.primaryLanguage()) ? request.primaryLanguage().trim() : null);
        repo.setDescription(request.description());
        if (request.isPrivate() != null) {
            repo.setPrivate(request.isPrivate());
        }
        if (request.autoSyncEnabled() != null) {
            repo.setAutoSyncEnabled(request.autoSyncEnabled());
        }

        Repository updated = repositoryEntityRepository.save(repo);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        activityLogService.record(updated.getProject(), actor, "REPOSITORY", updated.getId(), "REPOSITORY_UPDATED",
            "Updated repository details for " + updated.getFullName(), null);

        return repositoryMapper.toResponse(updated);
    }

    @Transactional
    public void removeRepository(Long id) {
        Repository repo = findRepositoryOrThrow(id);
        projectService.verifyProjectManagementAccess(repo.getProject());
        Project project = repo.getProject();
        String fullName = repo.getFullName();
        repositoryEntityRepository.delete(repo);

        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        activityLogService.record(project, actor, "REPOSITORY", id, "REPOSITORY_REMOVED",
            "Removed repository " + fullName + " from project " + project.getProjectKey(), null);
    }

    public RepositoryResponse syncRepository(Long id) {
        Long currentUserId = SecurityUtils.getCurrentUserId();
        SyncPrep prep = runInRequiresNewTx(() -> {
            Repository repo = findRepositoryOrThrow(id);
            projectService.verifyProjectMemberAccess(repo.getProject());
            User actor = userService.findUserOrThrow(currentUserId);
            // Strictly use only the authenticated caller's own GitHub OAuth token (never another user's private token)
            String userToken = resolveUserGitHubToken(actor.getId());
            repo.setSyncStatus(SyncStatus.SYNCING);
            repo.setSyncError(null);
            repositoryEntityRepository.save(repo);
            return new SyncPrep(repo.getFullName(), actor.getId(), userToken);
        });
        return executeSyncAfterPrep(id, prep);
    }

    public void syncRepositoryScheduled(Long id) {
        SyncPrep prep = runInRequiresNewTx(() -> {
            Repository repo = findRepositoryOrThrow(id);
            User owner = repo.getProject().getOwner();
            // Only use the project owner's OAuth token when their DevPulse account remains active
            String ownerToken = (owner != null && owner.isActive()) ? resolveUserGitHubToken(owner.getId()) : null;
            repo.setSyncStatus(SyncStatus.SYNCING);
            repo.setSyncError(null);
            repositoryEntityRepository.save(repo);
            return new SyncPrep(repo.getFullName(), owner != null ? owner.getId() : null, ownerToken);
        });
        executeSyncAfterPrep(id, prep);
    }

    private RepositoryResponse executeSyncAfterPrep(Long id, SyncPrep prep) {
        try {
            GitHubSyncSnapshot snapshot = gitHubIntegrationClient.fetchRepositorySnapshot(prep.fullName(), prep.userToken());
            return runInRequiresNewTx(() -> {
                Repository repo = findRepositoryOrThrow(id);
                User actor = prep.actorUserId() != null ? userService.findUserOrThrow(prep.actorUserId()) : null;
                if (StringUtils.hasText(snapshot.ownerLogin())) {
                    repo.setGithubOwner(snapshot.ownerLogin());
                }
                repo.setDefaultBranch(snapshot.defaultBranch());
                if (snapshot.primaryLanguage() != null) {
                    repo.setPrimaryLanguage(snapshot.primaryLanguage());
                }
                if (snapshot.description() != null) {
                    repo.setDescription(snapshot.description());
                }
                repo.setPrivate(snapshot.isPrivate());
                repo.setStarsCount(snapshot.starsCount());
                repo.setForksCount(snapshot.forksCount());
                repo.setOpenIssuesCount(snapshot.openIssuesCount());
                if (snapshot.branchNames() != null && !snapshot.branchNames().isEmpty()) {
                    repo.setBranchesCount(Math.max(snapshot.branchesCount(), snapshot.branchNames().size()));
                    String joined = String.join(", ", snapshot.branchNames());
                    repo.setBranchesSummary(joined.length() <= 950 ? joined : joined.substring(0, 950));
                } else {
                    repo.setBranchesCount(snapshot.branchesCount());
                }

                int addedCommits = upsertCommits(repo, snapshot.commits());
                int syncedPrs = upsertPullRequests(repo, snapshot.pullRequests());
                int syncedIssues = upsertIssues(repo, snapshot.issues(), actor);

                repo.setSyncStatus(SyncStatus.SYNCED);
                repo.setSyncError(null);
                repo.setLastSyncedAt(Instant.now());
                Repository synced = repositoryEntityRepository.save(repo);

                activityLogService.record(synced.getProject(), actor, "REPOSITORY", synced.getId(), "REPOSITORY_SYNCED",
                    "Synced repository " + synced.getFullName() + " (" + addedCommits + " new commits, "
                        + syncedPrs + " PRs, " + syncedIssues + " issues)", null);

                return repositoryMapper.toResponse(synced);
            });
        } catch (RuntimeException ex) {
            String safeError = sanitizeSyncError(ex);
            runInRequiresNewTx(() -> {
                Repository repo = findRepositoryOrThrow(id);
                repo.setSyncStatus(SyncStatus.FAILED);
                repo.setSyncError(safeError);
                repositoryEntityRepository.save(repo);
                return null;
            });
            throw ex;
        }
    }

    private <T> T runInRequiresNewTx(Supplier<T> action) {
        if (requiresNewTx != null) {
            return requiresNewTx.execute(status -> action.get());
        }
        return action.get();
    }

    private record SyncPrep(String fullName, Long actorUserId, String userToken) {}

    @Transactional(readOnly = true)
    public PagedResponse<CommitResponse> getRepositoryCommits(Long repositoryId, Pageable pageable) {
        Repository repo = findRepositoryOrThrow(repositoryId);
        projectService.verifyProjectMemberAccess(repo.getProject());
        return PagedResponse.from(commitRepository.findByRepositoryId(repositoryId, pageable),
            repositoryMapper::toCommitResponse);
    }

    @Transactional(readOnly = true)
    public PagedResponse<PullRequestResponse> getRepositoryPullRequests(Long repositoryId, Pageable pageable) {
        Repository repo = findRepositoryOrThrow(repositoryId);
        projectService.verifyProjectMemberAccess(repo.getProject());
        return PagedResponse.from(pullRequestRepository.findByRepositoryId(repositoryId, pageable),
            repositoryMapper::toPullRequestResponse);
    }

    public Repository findRepositoryOrThrow(Long id) {
        return repositoryEntityRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Repository not found with id: " + id));
    }

    private String resolveUserGitHubToken(Long userId) {
        return gitHubConnectionRepository.findByUserId(userId)
            .map(conn -> {
                try {
                    return tokenEncryptionService.decrypt(conn.getEncryptedAccessToken());
                } catch (RuntimeException ex) {
                    throw new ExternalIntegrationException(
                        "Stored GitHub OAuth token could not be decrypted. Please reconnect GitHub in Settings."
                    );
                }
            })
            .orElse(null);
    }

    private String sanitizeSyncError(RuntimeException ex) {
        String raw = (ex instanceof ExternalIntegrationException || ex instanceof ResourceNotFoundException)
            ? ex.getMessage()
            : "Repository synchronization failed (" + ex.getClass().getSimpleName() + ")";
        if (!StringUtils.hasText(raw)) {
            return "Repository synchronization failed.";
        }
        String sanitized = raw
            .replaceAll("(gh[pousr]_|github_pat_)[A-Za-z0-9_]+", "[REDACTED]")
            .replaceAll("(?i)(bearer\\s+)[A-Za-z0-9._-]+", "$1[REDACTED]")
            .replaceAll("(?i)(client_secret|access_token|refresh_token|password)=[^&\\s]+", "$1=[REDACTED]")
            .replaceAll("[\\r\\n\\t]+", " ")
            .trim();
        return sanitized.length() <= 450 ? sanitized : sanitized.substring(0, 450);
    }

    private int upsertCommits(Repository repo, List<GitHubSyncSnapshot.GitHubCommitData> commits) {
        int added = 0;
        for (GitHubSyncSnapshot.GitHubCommitData data : commits) {
            Optional<Commit> existingOpt = commitRepository.findByRepositoryIdAndCommitSha(repo.getId(), data.sha());
            if (existingOpt.isPresent()) {
                Commit existing = existingOpt.get();
                boolean needsStatsBackfill = existing.getAdditions() == 0
                    && existing.getDeletions() == 0
                    && existing.getChangedFiles() == 0
                    && (data.additions() > 0 || data.deletions() > 0 || data.changedFiles() > 0);
                if (needsStatsBackfill) {
                    existing.setAdditions(data.additions());
                    existing.setDeletions(data.deletions());
                    existing.setChangedFiles(data.changedFiles());
                    commitRepository.save(existing);
                }
                continue;
            }
            if (commitRepository.existsByRepositoryIdAndCommitSha(repo.getId(), data.sha())) {
                continue;
            }
            Commit commit = new Commit();
            commit.setRepository(repo);
            commit.setCommitSha(data.sha());
            commit.setMessage(data.message());
            commit.setAuthorName(data.authorName());
            commit.setAuthorEmail(data.authorEmail());
            commit.setBranchName(repo.getDefaultBranch());
            commit.setAdditions(data.additions());
            commit.setDeletions(data.deletions());
            commit.setChangedFiles(data.changedFiles());
            commit.setCommittedAt(data.committedAt());
            resolveLinkedUser(data.authorGithubLogin(), data.authorEmail()).ifPresent(commit::setAuthor);
            commitRepository.save(commit);
            added++;
        }
        return added;
    }

    private int upsertPullRequests(Repository repo, List<GitHubSyncSnapshot.GitHubPullRequestData> pullRequests) {
        int count = 0;
        for (GitHubSyncSnapshot.GitHubPullRequestData data : pullRequests) {
            PullRequest pr = pullRequestRepository.findByRepositoryIdAndPrNumber(repo.getId(), data.number())
                .orElseGet(PullRequest::new);
            pr.setRepository(repo);
            pr.setPrNumber(data.number());
            pr.setTitle(data.title());
            pr.setDescription(data.description());
            pr.setState(data.state());
            pr.setSourceBranch(data.sourceBranch());
            pr.setTargetBranch(data.targetBranch());
            pr.setAdditions(data.additions());
            pr.setDeletions(data.deletions());
            pr.setReviewCommentsCount(data.reviewCommentsCount());
            pr.setMergedAt(data.mergedAt());
            pr.setClosedAt(data.closedAt());
            if (data.githubCreatedAt() != null) {
                pr.setGithubCreatedAt(data.githubCreatedAt());
            }
            if (pr.getAuthor() == null) {
                resolveLinkedUser(data.authorGithubLogin(), null).ifPresent(pr::setAuthor);
            }
            PullRequest savedPr = pullRequestRepository.save(pr);
            if (notificationService != null && savedPr != null && savedPr.getState() == PullRequestState.OPEN) {
                notificationService.notifyPullRequestReviewRequired(savedPr);
            }
            count++;
        }
        return count;
    }

    private int upsertIssues(Repository repo, List<GitHubSyncSnapshot.GitHubIssueData> ghIssues, User fallbackReporter) {
        if (ghIssues == null || ghIssues.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (GitHubSyncSnapshot.GitHubIssueData data : ghIssues) {
            Optional<Issue> existingOpt = issueRepository.findByRepositoryIdAndExternalIssueNumber(repo.getId(), data.number());
            Issue issue = existingOpt.orElseGet(() -> {
                Issue created = new Issue();
                created.setProject(repo.getProject());
                created.setRepository(repo);
                created.setExternalIssueNumber(data.number());
                created.setIssueKey(generateExternalIssueKey(repo, data.number()));
                created.setReporter(resolveLinkedUser(data.authorGithubLogin(), null).orElse(fallbackReporter));
                created.setIssueType(classifyIssueType(data.labels()));
                created.setPriority(classifyPriority(data.labels()));
                created.setSeverity(classifySeverity(data.labels()));
                return created;
            });

            issue.setTitle(data.title());
            issue.setDescription(data.description());
            issue.setExternalUrl(data.htmlUrl());
            issue.setStatus(data.status());
            if (data.status() == IssueStatus.CLOSED) {
                if (issue.getResolvedAt() == null) {
                    issue.setResolvedAt(data.closedAt() != null ? data.closedAt() : Instant.now());
                }
            } else {
                issue.setResolvedAt(null);
            }
            if (issue.getAssignee() == null && StringUtils.hasText(data.assigneeGithubLogin())) {
                resolveLinkedUser(data.assigneeGithubLogin(), null).ifPresent(issue::setAssignee);
            }
            issueRepository.save(issue);
            count++;
        }
        return count;
    }

    private String generateExternalIssueKey(Repository repo, int number) {
        String base = repo.getProject().getProjectKey() + "-GH" + repo.getId() + "-" + number;
        if (!issueRepository.existsByIssueKeyIgnoreCase(base)) {
            return base;
        }
        return repo.getProject().getProjectKey() + "-GH" + repo.getId() + "-" + number + "-" + System.currentTimeMillis() % 1000;
    }

    private IssueType classifyIssueType(List<String> labels) {
        if (labels.stream().anyMatch(l -> l.contains("security") || l.contains("vuln"))) {
            return IssueType.VULNERABILITY;
        }
        if (labels.stream().anyMatch(l -> l.contains("perf"))) {
            return IssueType.PERFORMANCE;
        }
        if (labels.stream().anyMatch(l -> l.contains("debt") || l.contains("refactor"))) {
            return IssueType.TECH_DEBT;
        }
        return IssueType.BUG;
    }

    private Priority classifyPriority(List<String> labels) {
        if (labels.stream().anyMatch(l -> l.contains("critical") || l.contains("p0") || l.contains("urgent"))) {
            return Priority.CRITICAL;
        }
        if (labels.stream().anyMatch(l -> l.contains("high") || l.contains("p1"))) {
            return Priority.HIGH;
        }
        if (labels.stream().anyMatch(l -> l.contains("low"))) {
            return Priority.LOW;
        }
        return Priority.MEDIUM;
    }

    private Severity classifySeverity(List<String> labels) {
        if (labels.stream().anyMatch(l -> l.contains("blocker") || l.contains("critical"))) {
            return Severity.BLOCKER;
        }
        if (labels.stream().anyMatch(l -> l.contains("major") || l.contains("high"))) {
            return Severity.MAJOR;
        }
        return Severity.MODERATE;
    }

    private Optional<User> resolveLinkedUser(String githubLogin, String email) {
        if (StringUtils.hasText(githubLogin)) {
            Optional<User> byGithub = userRepository.findByGithubUsernameIgnoreCase(githubLogin);
            if (byGithub.isPresent()) {
                return byGithub;
            }
        }
        if (StringUtils.hasText(email)) {
            return userRepository.findByEmailIgnoreCase(email);
        }
        return Optional.empty();
    }

    private List<ContributorStatsResponse> aggregateContributors(List<Commit> commits, List<PullRequest> prs) {
        Map<String, ContributorAccumulator> map = new LinkedHashMap<>();
        for (Commit c : commits) {
            String key = c.getAuthor() != null ? "user:" + c.getAuthor().getId()
                : (StringUtils.hasText(c.getAuthorEmail()) ? "email:" + c.getAuthorEmail().toLowerCase()
                : "name:" + c.getAuthorName().toLowerCase());
            ContributorAccumulator acc = map.computeIfAbsent(key, k -> new ContributorAccumulator(
                c.getAuthor() != null ? c.getAuthor().getFullName() : c.getAuthorName(),
                c.getAuthorEmail(),
                c.getAuthor() != null ? c.getAuthor().getId() : null,
                c.getAuthor() != null ? c.getAuthor().getUsername() : null
            ));
            acc.commits++;
            acc.additions += c.getAdditions();
            acc.deletions += c.getDeletions();
        }
        for (PullRequest pr : prs) {
            if (pr.getAuthor() == null) {
                continue;
            }
            String key = "user:" + pr.getAuthor().getId();
            ContributorAccumulator acc = map.computeIfAbsent(key, k -> new ContributorAccumulator(
                pr.getAuthor().getFullName(),
                pr.getAuthor().getEmail(),
                pr.getAuthor().getId(),
                pr.getAuthor().getUsername()
            ));
            acc.prs++;
            if (pr.getState() == PullRequestState.MERGED) {
                acc.mergedPrs++;
            }
        }
        return map.values().stream()
            .sorted((a, b) -> Long.compare(b.commits + b.prs, a.commits + a.prs))
            .map(a -> new ContributorStatsResponse(
                a.authorName, a.authorEmail, a.userId, a.username,
                a.commits, a.prs, a.mergedPrs, a.additions, a.deletions
            ))
            .toList();
    }

    private static class ContributorAccumulator {
        final String authorName;
        final String authorEmail;
        final Long userId;
        final String username;
        long commits;
        long prs;
        long mergedPrs;
        long additions;
        long deletions;

        ContributorAccumulator(String authorName, String authorEmail, Long userId, String username) {
            this.authorName = authorName;
            this.authorEmail = authorEmail;
            this.userId = userId;
            this.username = username;
        }
    }
}
