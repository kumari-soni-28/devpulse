package com.devpulse.repository;

import com.devpulse.entity.GitHubConnection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface GitHubConnectionRepository extends JpaRepository<GitHubConnection, Long> {
    Optional<GitHubConnection> findByUserId(Long userId);
    void deleteByUserId(Long userId);
}
