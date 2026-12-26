package com.devpulse.entity;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Persists GitHub API rate-limit quota and cooldown state per hashed credential/anonymous scope
 * so multiple backend instances and restarts enforce Reset / Retry-After limits consistently.
 */
@Entity
@Table(
    name = "github_rate_limit_states",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_github_rate_limit_scope", columnNames = "scope_key")
    }
)
public class GitHubRateLimitState extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "scope_key", nullable = false, length = 100)
    private String scopeKey;

    @Column(name = "rate_limit_limit")
    private Integer rateLimitLimit;

    @Column(name = "rate_limit_remaining")
    private Integer rateLimitRemaining;

    @Column(name = "rate_limit_reset_at")
    private Instant rateLimitResetAt;

    @Column(name = "blocked_until")
    private Instant blockedUntil;

    @Column(name = "last_error_reason", length = 400)
    private String lastErrorReason;

    public GitHubRateLimitState() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getScopeKey() {
        return scopeKey;
    }

    public void setScopeKey(String scopeKey) {
        this.scopeKey = scopeKey;
    }

    public Integer getRateLimitLimit() {
        return rateLimitLimit;
    }

    public void setRateLimitLimit(Integer rateLimitLimit) {
        this.rateLimitLimit = rateLimitLimit;
    }

    public Integer getRateLimitRemaining() {
        return rateLimitRemaining;
    }

    public void setRateLimitRemaining(Integer rateLimitRemaining) {
        this.rateLimitRemaining = rateLimitRemaining;
    }

    public Instant getRateLimitResetAt() {
        return rateLimitResetAt;
    }

    public void setRateLimitResetAt(Instant rateLimitResetAt) {
        this.rateLimitResetAt = rateLimitResetAt;
    }

    public Instant getBlockedUntil() {
        return blockedUntil;
    }

    public void setBlockedUntil(Instant blockedUntil) {
        this.blockedUntil = blockedUntil;
    }

    public String getLastErrorReason() {
        return lastErrorReason;
    }

    public void setLastErrorReason(String lastErrorReason) {
        this.lastErrorReason = lastErrorReason;
    }
}
