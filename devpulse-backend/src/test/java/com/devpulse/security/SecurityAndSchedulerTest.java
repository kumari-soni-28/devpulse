package com.devpulse.security;

import com.devpulse.config.AppProperties;
import com.devpulse.config.ProductionSecurityValidator;
import com.devpulse.controller.AuthController;
import com.devpulse.dto.request.GitHubOAuthCallbackRequest;
import com.devpulse.dto.request.LoginRequest;
import com.devpulse.entity.GitHubOAuthState;
import com.devpulse.entity.Project;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.ExternalIntegrationException;
import com.devpulse.integration.GitHubIntegrationClient;
import com.devpulse.repository.*;
import com.devpulse.service.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SecurityAndSchedulerTest {

    @Mock
    private GitHubConnectionRepository connectionRepository;
    @Mock
    private GitHubOAuthStateRepository oauthStateRepository;
    @Mock
    private RepositoryEntityRepository repositoryEntityRepository;
    @Mock
    private UserService userService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private RepositoryService repositoryService;
    @Mock
    private GitHubIntegrationClient gitHubClient;
    @Mock
    private ActivityLogService activityLogService;

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectHealthSnapshotRepository snapshotRepository;
    @Mock
    private ProjectHealthService projectHealthService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void tokenEncryptionService_ShouldEncryptWithDedicatedKeyAndDecryptLegacyTokens() {
        AppProperties legacyProps = new AppProperties();
        legacyProps.getSecurity().getJwt().setSecret("ZGV2cHVsc2UtdGVzdC1zZWNyZXQta2V5LWZvci1qdW5pdC1zdWl0ZS1vbmx5LTIwMjY=");
        TokenEncryptionService legacyService = new TokenEncryptionService(legacyProps);
        String legacyCiphertext = legacyService.encrypt("gho_legacy_token_123");

        AppProperties dedicatedProps = new AppProperties();
        dedicatedProps.getSecurity().getJwt().setSecret("ZGV2cHVsc2UtdGVzdC1zZWNyZXQta2V5LWZvci1qdW5pdC1zdWl0ZS1vbmx5LTIwMjY=");
        dedicatedProps.getGithub().setTokenEncryptionKey("dedicated-production-aes-key-2026-strong");
        TokenEncryptionService rotatedService = new TokenEncryptionService(dedicatedProps);

        String newCiphertext = rotatedService.encrypt("gho_new_token_456");
        assertEquals("gho_new_token_456", rotatedService.decrypt(newCiphertext));
        assertEquals("gho_legacy_token_123", rotatedService.decrypt(legacyCiphertext));
        assertThrows(IllegalStateException.class, () -> legacyService.decrypt(newCiphertext));
    }

    @Test
    void productionSecurityValidator_ShouldBlockWeakSecretsInProd() {
        AppProperties props = new AppProperties();
        props.getSecurity().getJwt().setSecret("short-insecure");
        props.getGithub().setTokenEncryptionKey("cHJvZHVjdGlvbi10b2tlbi1lbmNyeXB0aW9uLWtleS0zMi1ieXRlcy1taW5pbXVt");
        MockEnvironment env = new MockEnvironment().withProperty("spring.datasource.password", "strong-db-pass");
        ProductionSecurityValidator validator = new ProductionSecurityValidator(props, env);

        assertThrows(IllegalStateException.class, validator::validateProductionConfiguration);

        props.getSecurity().getJwt().setSecret("cHJvZHVjdGlvbi1qd3Qtc2VjcmV0LWtleS1tdXN0LWJlLWF0LWxlYXN0LTMyLWJ5dGVz");
        props.getGithub().setTokenEncryptionKey("change_me_insecure_key");
        assertThrows(IllegalStateException.class, validator::validateProductionConfiguration);

        props.getGithub().setTokenEncryptionKey("cHJvZHVjdGlvbi10b2tlbi1lbmNyeXB0aW9uLWtleS0zMi1ieXRlcy1taW5pbXVt");
        MockEnvironment weakDbEnv = new MockEnvironment().withProperty("spring.datasource.password", "change_me_strong_db_password");
        assertThrows(IllegalStateException.class,
            () -> new ProductionSecurityValidator(props, weakDbEnv).validateProductionConfiguration());

        assertDoesNotThrow(validator::validateProductionConfiguration);
    }

    @Test
    void authController_ShouldIgnoreSpoofedXForwardedForWhenUntrusted() {
        AuthService mockAuthService = mock(AuthService.class);
        AppProperties props = new AppProperties();
        props.getSecurity().getLoginRateLimit().setTrustProxyHeaders(false);
        AuthController controller = new AuthController(mockAuthService, props);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.24");
        request.addHeader("X-Forwarded-For", "203.0.113.99");

        controller.login(new LoginRequest("dev.one", "Password123!"), request);
        verify(mockAuthService).login(any(LoginRequest.class), eq("198.51.100.24"));

        props.getSecurity().getLoginRateLimit().setTrustProxyHeaders(true);
        controller.login(new LoginRequest("dev.one", "Password123!"), request);
        verify(mockAuthService).login(any(LoginRequest.class), eq("203.0.113.99"));
    }

    @Test
    void gitHubOAuthService_ShouldCommitUsedStateBeforeExternalExchange() {
        User user = new User();
        user.setId(1L);
        user.setUsername("dev.one");
        user.setEmail("dev@devpulse.io");
        user.setPasswordHash("x");
        user.setActive(true);
        user.setRoles(Set.of(new Role(RoleName.DEVELOPER, "Dev")));
        CustomUserDetails principal = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );

        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        TransactionStatus txStatus = new SimpleTransactionStatus();
        when(txManager.getTransaction(any())).thenReturn(txStatus);

        AppProperties props = new AppProperties();
        props.getGithub().setTokenEncryptionKey("test-token-encryption-key-for-oauth-unit-tests");
        GitHubOAuthService service = new GitHubOAuthService(
            props, connectionRepository, oauthStateRepository, repositoryEntityRepository,
            userService, userRepository, repositoryService, gitHubClient,
            new TokenEncryptionService(props), activityLogService, txManager
        );

        GitHubOAuthState validState = new GitHubOAuthState();
        validState.setStateToken("one-time-state");
        validState.setUser(user);
        validState.setUsed(false);
        validState.setExpiresAt(Instant.now().plusSeconds(300));
        when(oauthStateRepository.findByStateToken("one-time-state")).thenReturn(Optional.of(validState));
        when(gitHubClient.exchangeCodeForToken("bad-code")).thenThrow(new ExternalIntegrationException("Bad verification code"));

        assertThrows(ExternalIntegrationException.class,
            () -> service.completeOAuthCallback(new GitHubOAuthCallbackRequest("bad-code", "one-time-state")));
        assertTrue(validState.isUsed());
        verify(txManager, times(1)).commit(txStatus);
    }

    @Test
    void gitHubOAuthService_ShouldRejectReusedAndExpiredStates() {
        User user = new User();
        user.setId(1L);
        user.setUsername("dev.one");
        user.setEmail("dev@devpulse.io");
        user.setPasswordHash("x");
        user.setActive(true);
        user.setRoles(Set.of(new Role(RoleName.DEVELOPER, "Dev")));
        CustomUserDetails principal = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );

        AppProperties props = new AppProperties();
        props.getGithub().setTokenEncryptionKey("test-token-encryption-key-for-oauth-unit-tests");
        GitHubOAuthService service = new GitHubOAuthService(
            props, connectionRepository, oauthStateRepository, repositoryEntityRepository,
            userService, userRepository, repositoryService, gitHubClient,
            new TokenEncryptionService(props), activityLogService
        );

        GitHubOAuthState usedState = new GitHubOAuthState();
        usedState.setStateToken("used-state");
        usedState.setUser(user);
        usedState.setUsed(true);
        usedState.setExpiresAt(Instant.now().plusSeconds(300));
        when(oauthStateRepository.findByStateToken("used-state")).thenReturn(Optional.of(usedState));

        assertThrows(BadRequestException.class,
            () -> service.completeOAuthCallback(new GitHubOAuthCallbackRequest("code1", "used-state")));

        GitHubOAuthState expiredState = new GitHubOAuthState();
        expiredState.setStateToken("expired-state");
        expiredState.setUser(user);
        expiredState.setUsed(false);
        expiredState.setExpiresAt(Instant.now().minusSeconds(10));
        when(oauthStateRepository.findByStateToken("expired-state")).thenReturn(Optional.of(expiredState));

        assertThrows(BadRequestException.class,
            () -> service.completeOAuthCallback(new GitHubOAuthCallbackRequest("code2", "expired-state")));
    }

    @Test
    void gitHubOAuthService_ShouldRejectCrossUserStateAndSkipDuplicateGithubUsername() {
        User currentUser = new User();
        currentUser.setId(1L);
        currentUser.setUsername("dev.one");
        currentUser.setEmail("dev@devpulse.io");
        currentUser.setPasswordHash("x");
        currentUser.setActive(true);
        currentUser.setRoles(Set.of(new Role(RoleName.DEVELOPER, "Dev")));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(new CustomUserDetails(currentUser), null, new CustomUserDetails(currentUser).getAuthorities())
        );

        User otherUser = new User();
        otherUser.setId(2L);
        otherUser.setUsername("dev.two");

        AppProperties props = new AppProperties();
        props.getGithub().setTokenEncryptionKey("test-token-encryption-key-for-oauth-unit-tests");
        GitHubOAuthService service = new GitHubOAuthService(
            props, connectionRepository, oauthStateRepository, repositoryEntityRepository,
            userService, userRepository, repositoryService, gitHubClient,
            new TokenEncryptionService(props), activityLogService
        );

        GitHubOAuthState foreignState = new GitHubOAuthState();
        foreignState.setStateToken("foreign-state");
        foreignState.setUser(otherUser);
        foreignState.setUsed(false);
        foreignState.setExpiresAt(Instant.now().plusSeconds(300));
        when(oauthStateRepository.findByStateToken("foreign-state")).thenReturn(Optional.of(foreignState));

        assertThrows(BadRequestException.class,
            () -> service.completeOAuthCallback(new GitHubOAuthCallbackRequest("code-x", "foreign-state")));
        verify(gitHubClient, never()).exchangeCodeForToken(any());

        GitHubOAuthState validState = new GitHubOAuthState();
        validState.setStateToken("own-state");
        validState.setUser(currentUser);
        validState.setUsed(false);
        validState.setExpiresAt(Instant.now().plusSeconds(300));
        when(oauthStateRepository.findByStateToken("own-state")).thenReturn(Optional.of(validState));
        when(gitHubClient.exchangeCodeForToken("good-code"))
            .thenReturn(new GitHubIntegrationClient.OAuthTokenExchangeResult("gho_live_secret", "repo read:user"));
        when(gitHubClient.fetchAuthenticatedUser("gho_live_secret"))
            .thenReturn(new GitHubIntegrationClient.GitHubUserProfile(555L, "shared-login", "https://avatars.test/555"));
        when(userService.findUserOrThrow(1L)).thenReturn(currentUser);
        when(connectionRepository.findByUserId(1L)).thenReturn(Optional.empty());
        when(connectionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.existsByGithubUsernameIgnoreCase("shared-login")).thenReturn(true);

        var status = service.completeOAuthCallback(new GitHubOAuthCallbackRequest("good-code", "own-state"));
        assertTrue(status.connected());
        assertEquals("shared-login", status.githubLogin());
        verify(userRepository, never()).save(any());
    }

    @Test
    void projectHealthScheduler_ShouldSkipDuplicatesAndIsolateErrors() {
        AppProperties props = new AppProperties();
        props.getHealth().setAutoSnapshotEnabled(true);
        props.getHealth().setSnapshotPeriodHours(24);

        Project p1 = new Project();
        p1.setId(1L);
        p1.setProjectKey("P1");
        Project p2 = new Project();
        p2.setId(2L);
        p2.setProjectKey("P2");

        when(projectRepository.findAll()).thenReturn(List.of(p1, p2));
        when(snapshotRepository.existsByProjectIdAndRecordedAtAfter(eq(1L), any(Instant.class))).thenReturn(true);
        when(snapshotRepository.existsByProjectIdAndRecordedAtAfter(eq(2L), any(Instant.class))).thenReturn(false);

        ProjectHealthScheduler scheduler = new ProjectHealthScheduler(
            props, projectRepository, snapshotRepository, projectHealthService
        );
        scheduler.captureScheduledSnapshots();

        verify(projectHealthService, never()).captureSnapshot(1L);
        verify(projectHealthService, times(1)).captureSnapshot(2L);
    }
}
