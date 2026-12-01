package com.devpulse.repository;

import com.devpulse.entity.GitHubOAuthState;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

public interface GitHubOAuthStateRepository extends JpaRepository<GitHubOAuthState, Long> {
    Optional<GitHubOAuthState> findByStateToken(String stateToken);
    void deleteByExpiresAtBeforeOrUsedTrue(Instant cutoff);
}
