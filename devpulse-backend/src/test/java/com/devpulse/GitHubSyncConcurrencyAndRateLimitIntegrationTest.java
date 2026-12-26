package com.devpulse;

import com.devpulse.dto.request.LoginRequest;
import com.devpulse.entity.*;
import com.devpulse.entity.enums.*;
import com.devpulse.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GitHubSyncConcurrencyAndRateLimitIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private ProjectMemberRepository projectMemberRepository;
    @Autowired private RepositoryEntityRepository repositoryEntityRepository;
    @Autowired private GitHubRateLimitStateRepository rateLimitStateRepository;
    @Autowired private CommitRepository commitRepository;
    @Autowired private TransactionTemplate txTemplate;

    private String loginAsPm(String prefix) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Role pmRole = roleRepository.findByName(RoleName.PROJECT_MANAGER).orElseThrow();
        User u = new User();
        u.setUsername(prefix + "." + suffix);
        u.setEmail(prefix + "." + suffix + "@devpulse.io");
        u.setPasswordHash(passwordEncoder.encode("StrongPass123!"));
        u.setFullName("PM " + suffix);
        u.setActive(true);
        u.setRoles(Set.of(pmRole));
        u = userRepository.save(u);

        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequest(u.getUsername(), "StrongPass123!"))))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText() + "|" + u.getId();
    }

    @Test
    void databaseSyncLockCooldownAndCandidateQueries_ShouldPreventOverlapsAcrossInstances() throws Exception {
        String[] authParts = loginAsPm("syncguard").split("\\|");
        String jwt = authParts[0];
        long userId = Long.parseLong(authParts[1]);
        User owner = userRepository.findById(userId).orElseThrow();

        Project project = new Project();
        project.setProjectKey("SG" + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
        project.setName("Sync Guard Project");
        project.setOwner(owner);
        project.setStatus(ProjectStatus.ACTIVE);
        project = projectRepository.save(project);

        ProjectMember member = new ProjectMember();
        member.setProject(project);
        member.setUser(owner);
        member.setProjectRole(ProjectRole.OWNER);
        projectMemberRepository.save(member);

        Repository lockedRepo = new Repository();
        lockedRepo.setProject(project);
        lockedRepo.setName("metro-route-finder");
        lockedRepo.setFullName("Kartik-Yadav0001/metro-route-finder-" + UUID.randomUUID().toString().substring(0, 4));
        lockedRepo.setRepoUrl("https://github.com/" + lockedRepo.getFullName());
        lockedRepo.setDefaultBranch("main");
        lockedRepo.setAutoSyncEnabled(true);
        lockedRepo.setSyncStatus(SyncStatus.SYNCED);
        lockedRepo.setLastSyncedAt(Instant.now().minusSeconds(1800));
        lockedRepo = repositoryEntityRepository.save(lockedRepo);
        final Long repoId = lockedRepo.getId();

        // Preserve existing commit even when subsequent operations lock/fail
        Commit existingCommit = new Commit();
        existingCommit.setRepository(lockedRepo);
        existingCommit.setCommitSha("keep-" + UUID.randomUUID().toString().substring(0, 8));
        existingCommit.setMessage("preserve commit");
        existingCommit.setAuthorName("Kartik");
        existingCommit.setCommittedAt(Instant.now().minusSeconds(3600));
        commitRepository.save(existingCommit);

        // 1. Atomic cross-instance DB lock allows ONLY the first acquirer
        Instant now = Instant.now();
        int firstAcquire = txTemplate.execute(s ->
            repositoryEntityRepository.acquireSyncLock(repoId, now, now.plusSeconds(120), "Fetching commits")
        );
        int secondAcquire = txTemplate.execute(s ->
            repositoryEntityRepository.acquireSyncLock(repoId, now, now.plusSeconds(120), "Duplicate caller")
        );
        assertEquals(1, firstAcquire);
        assertEquals(0, secondAcquire);

        // Manual sync endpoint rejects overlapping request with 409 Conflict
        mockMvc.perform(post("/api/v1/repositories/" + repoId + "/sync")
                .header("Authorization", "Bearer " + jwt))
            .andExpect(status().isConflict());

        // Scheduler candidate query excludes locked repo
        List<Repository> candidatesWhileLocked = repositoryEntityRepository.findScheduledSyncCandidates(Instant.now());
        assertTrue(candidatesWhileLocked.stream().noneMatch(r -> r.getId().equals(repoId)));

        // Expired lease can be recovered cleanly
        int expiredReacquire = txTemplate.execute(s ->
            repositoryEntityRepository.acquireSyncLock(repoId, now.plusSeconds(200), now.plusSeconds(500), "Recovered lock")
        );
        assertEquals(1, expiredReacquire);

        // 2. Cooldown persistence & HTTP 429 + Retry-After header enforcement without hitting GitHub
        Instant retryAt = Instant.now().plusSeconds(420);
        txTemplate.executeWithoutResult(s -> {
            Repository r = repositoryEntityRepository.findById(repoId).orElseThrow();
            r.setSyncStatus(SyncStatus.FAILED);
            r.setSyncLockedUntil(null);
            r.setSyncProgress(null);
            r.setSyncError("GitHub API rate limit exceeded. Resets at " + retryAt);
            r.setNextRetryAt(retryAt);
            r.setRateLimitLimit(60);
            r.setRateLimitRemaining(0);
            r.setRateLimitResetAt(retryAt);
            repositoryEntityRepository.save(r);
        });

        GitHubRateLimitState scopeState = new GitHubRateLimitState();
        scopeState.setScopeKey("test-scope-" + UUID.randomUUID());
        scopeState.setRateLimitLimit(60);
        scopeState.setRateLimitRemaining(0);
        scopeState.setRateLimitResetAt(retryAt);
        scopeState.setBlockedUntil(retryAt);
        scopeState.setLastErrorReason("Primary 403 rate limit");
        rateLimitStateRepository.save(scopeState);

        mockMvc.perform(post("/api/v1/repositories/" + repoId + "/sync")
                .header("Authorization", "Bearer " + jwt))
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists("Retry-After"))
            .andExpect(jsonPath("$.message", containsString("cooldown")));

        mockMvc.perform(get("/api/v1/repositories/" + repoId)
                .header("Authorization", "Bearer " + jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.rateLimitRemaining").value(0))
            .andExpect(jsonPath("$.rateLimitLimit").value(60))
            .andExpect(jsonPath("$.nextRetryAt").isNotEmpty());

        assertEquals(1, commitRepository.findByRepositoryId(repoId).size());
    }
}
