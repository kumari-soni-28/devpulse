package com.devpulse.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(
    name = "commits",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_commits_repo_sha", columnNames = {"repository_id", "commit_sha"})
    },
    indexes = {
        @Index(name = "idx_commits_repository_id", columnList = "repository_id"),
        @Index(name = "idx_commits_author_id", columnList = "author_id"),
        @Index(name = "idx_commits_committed_at", columnList = "committed_at")
    }
)
public class Commit extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false, foreignKey = @ForeignKey(name = "fk_commits_repository"))
    private Repository repository;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id", foreignKey = @ForeignKey(name = "fk_commits_author"))
    private User author;

    @Column(name = "commit_sha", nullable = false, length = 64)
    private String commitSha;

    @Column(name = "message", nullable = false, length = 4000)
    private String message;

    @Column(name = "author_name", nullable = false, length = 120)
    private String authorName;

    @Column(name = "author_email", length = 150)
    private String authorEmail;

    @Column(name = "branch_name", length = 120)
    private String branchName;

    @Column(name = "additions", nullable = false)
    private int additions = 0;

    @Column(name = "deletions", nullable = false)
    private int deletions = 0;

    @Column(name = "changed_files", nullable = false)
    private int changedFiles = 0;

    @Column(name = "committed_at", nullable = false)
    private Instant committedAt;

    public Commit() {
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

    public String getCommitSha() {
        return commitSha;
    }

    public void setCommitSha(String commitSha) {
        this.commitSha = commitSha;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getAuthorName() {
        return authorName;
    }

    public void setAuthorName(String authorName) {
        this.authorName = authorName;
    }

    public String getAuthorEmail() {
        return authorEmail;
    }

    public void setAuthorEmail(String authorEmail) {
        this.authorEmail = authorEmail;
    }

    public String getBranchName() {
        return branchName;
    }

    public void setBranchName(String branchName) {
        this.branchName = branchName;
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

    public int getChangedFiles() {
        return changedFiles;
    }

    public void setChangedFiles(int changedFiles) {
        this.changedFiles = changedFiles;
    }

    public Instant getCommittedAt() {
        return committedAt;
    }

    public void setCommittedAt(Instant committedAt) {
        this.committedAt = committedAt;
    }
}
