package com.devpulse.repository;

import com.devpulse.entity.GitHubRateLimitState;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface GitHubRateLimitStateRepository extends JpaRepository<GitHubRateLimitState, Long> {
    Optional<GitHubRateLimitState> findByScopeKey(String scopeKey);
}
