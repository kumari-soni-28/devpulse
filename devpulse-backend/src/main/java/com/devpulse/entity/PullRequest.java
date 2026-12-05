package com.devpulse.entity;

import com.devpulse.entity.enums.PullRequestState;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(
    name = "pull_requests",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_pull_requests_repo_number", columnNames = {"repository_id", "pr_number"})
    },
    indexes = {
        @Index(name = "idx_pull_requests_repository_id", columnList = "repository_id"),
        @Index(name = "idx_pull_requests_author_id", columnList = "author_id"),
        @Index(name = "idx_pull_requests_state", columnList = "state")
    }
)
public class PullRequest extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false, foreignKey = @ForeignKey(name = "fk_pull_requests_repository"))
    private Repository repository;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id", foreignKey = @ForeignKey(name = "fk_pull_requests_author"))
    private User author;

    @Column(name = "pr_number", nullable = false)
    private Integer prNumber;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "description", length = 4000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 20)
    private PullRequestState state = PullRequestState.OPEN;

    @Column(name = "source_branch", nullable = false, length = 120)
    private String sourceBranch;

    @Column(name = "target_branch", nullable = false, length = 120)
    private String targetBranch;

    @Column(name = "additions", nullable = false)
    private int additions = 0;

    @Column(name = "deletions", nullable = false)
    private int deletions = 0;

    @Column(name = "review_comments_count", nullable = false)
    private int reviewCommentsCount = 0;

    @Column(name = "merged_at")
    private Instant mergedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "github_created_at")
    private Instant githubCreatedAt;

    public PullRequest() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Repository getRepository() {
        return repository;
    }

    public void setRepository(Repository repository) {
        this.repository = repository;
    }

    public User getAuthor() {
        return author;
    }

    public void setAuthor(User author) {
        this.author = author;
    }

    public Integer getPrNumber() {
        return prNumber;
    }

    public void setPrNumber(Integer prNumber) {
        this.prNumber = prNumber;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public PullRequestState getState() {
        return state;
    }

    public void setState(PullRequestState state) {
        this.state = state;
    }

    public String getSourceBranch() {
        return sourceBranch;
    }

    public void setSourceBranch(String sourceBranch) {
        this.sourceBranch = sourceBranch;
    }

    public String getTargetBranch() {
        return targetBranch;
    }

    public void setTargetBranch(String targetBranch) {
        this.targetBranch = targetBranch;
    }

    public int getAdditions() {
        return additions;
    }

    public void setAdditions(int additions) {
        this.additions = additions;
    }

    public int getDeletions() {
        return deletions;
    }

    public void setDeletions(int deletions) {
        this.deletions = deletions;
    }

    public int getReviewCommentsCount() {
        return reviewCommentsCount;
    }

    public void setReviewCommentsCount(int reviewCommentsCount) {
        this.reviewCommentsCount = reviewCommentsCount;
    }

    public Instant getMergedAt() {
        return mergedAt;
    }

    public void setMergedAt(Instant mergedAt) {
        this.mergedAt = mergedAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(Instant closedAt) {
        this.closedAt = closedAt;
    }

    public Instant getGithubCreatedAt() {
        return githubCreatedAt;
    }

    public void setGithubCreatedAt(Instant githubCreatedAt) {
        this.githubCreatedAt = githubCreatedAt;
    }
}
