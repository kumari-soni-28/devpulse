package com.devpulse.mapper;

import com.devpulse.dto.response.CommitResponse;
import com.devpulse.dto.response.PullRequestResponse;
import com.devpulse.dto.response.RepositoryResponse;
import com.devpulse.entity.Commit;
import com.devpulse.entity.PullRequest;
import com.devpulse.entity.Repository;
import org.springframework.stereotype.Component;

@Component
public class RepositoryMapper {

    public RepositoryResponse toResponse(Repository repository) {
        String owner = repository.getGithubOwner();
        if ((owner == null || owner.isBlank()) && repository.getFullName() != null && repository.getFullName().contains("/")) {
            owner = repository.getFullName().substring(0, repository.getFullName().indexOf('/'));
        }
        return new RepositoryResponse(
            repository.getId(),
            repository.getProject().getId(),
            repository.getProject().getProjectKey(),
            repository.getName(),
            repository.getFullName(),
            owner,
            repository.getProvider(),
            repository.getRepoUrl(),
            repository.getDefaultBranch(),
            repository.getPrimaryLanguage(),
            repository.getDescription(),
            repository.isPrivate(),
            repository.isAutoSyncEnabled(),
            repository.getStarsCount(),
            repository.getForksCount(),
            repository.getOpenIssuesCount(),
            repository.getBranchesCount(),
            repository.getBranchesSummary(),
            repository.getSyncStatus(),
            repository.getSyncError(),
            repository.getLastSyncedAt(),
            repository.getCreatedAt(),
            repository.getUpdatedAt(),
            repository.getSyncProgress(),
            repository.getNextRetryAt(),
            repository.getRateLimitRemaining(),
            repository.getRateLimitLimit(),
            repository.getRateLimitResetAt(),
            repository.getLastCommitSyncedAt(),
            repository.getLastPrSyncedAt(),
            repository.getLastIssueSyncedAt()
        );
    }

    public CommitResponse toCommitResponse(Commit commit) {
        return new CommitResponse(
            commit.getId(),
            commit.getRepository().getId(),
            commit.getCommitSha(),
            commit.getMessage(),
            commit.getAuthorName(),
            commit.getAuthorEmail(),
            commit.getAuthor() != null ? commit.getAuthor().getId() : null,
            commit.getBranchName(),
            commit.getAdditions(),
            commit.getDeletions(),
            commit.getChangedFiles(),
            commit.getCommittedAt()
        );
    }

    public PullRequestResponse toPullRequestResponse(PullRequest pr) {
        return new PullRequestResponse(
            pr.getId(),
            pr.getRepository().getId(),
            pr.getPrNumber(),
            pr.getTitle(),
            pr.getDescription(),
            pr.getState(),
            pr.getSourceBranch(),
            pr.getTargetBranch(),
            pr.getAuthor() != null ? pr.getAuthor().getId() : null,
            pr.getAuthor() != null ? pr.getAuthor().getUsername() : null,
            pr.getAdditions(),
            pr.getDeletions(),
            pr.getReviewCommentsCount(),
            pr.getMergedAt(),
            pr.getClosedAt(),
            pr.getGithubCreatedAt(),
            pr.getCreatedAt()
        );
    }
}
