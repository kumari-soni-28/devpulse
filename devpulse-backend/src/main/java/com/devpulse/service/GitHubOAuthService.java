package com.devpulse.service;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.request.GitHubImportRepositoryRequest;
import com.devpulse.dto.request.GitHubOAuthCallbackRequest;
import com.devpulse.dto.request.RepositoryRequest;
import com.devpulse.dto.response.*;
import com.devpulse.entity.GitHubConnection;
import com.devpulse.entity.GitHubOAuthState;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.GitProvider;
import com.devpulse.exception.BadRequestException;
import com.devpulse.integration.GitHubIntegrationClient;
import com.devpulse.integration.GitHubSyncSnapshot;
import com.devpulse.repository.GitHubConnectionRepository;
import com.devpulse.repository.GitHubOAuthStateRepository;
import com.devpulse.repository.RepositoryEntityRepository;
import com.devpulse.repository.UserRepository;
import com.devpulse.security.SecurityUtils;
import com.devpulse.security.TokenEncryptionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class GitHubOAuthService {

    private final AppProperties appProperties;
    private final GitHubConnectionRepository connectionRepository;
    private final GitHubOAuthStateRepository oauthStateRepository;
    private final RepositoryEntityRepository repositoryEntityRepository;
    private final UserService userService;
    private final UserRepository userRepository;
    private final RepositoryService repositoryService;
    private final GitHubIntegrationClient gitHubClient;
    private final TokenEncryptionService tokenEncryptionService;
    private final ActivityLogService activityLogService;
    private final TransactionTemplate requiresNewTx;

    public GitHubOAuthService(
            AppProperties appProperties,
            GitHubConnectionRepository connectionRepository,
            GitHubOAuthStateRepository oauthStateRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            UserService userService,
            UserRepository userRepository,
            RepositoryService repositoryService,
            GitHubIntegrationClient gitHubClient,
            TokenEncryptionService tokenEncryptionService,
            ActivityLogService activityLogService
    ) {
        this(appProperties, connectionRepository, oauthStateRepository, repositoryEntityRepository,
            userService, userRepository, repositoryService, gitHubClient, tokenEncryptionService, activityLogService, null);
    }

    @Autowired
    public GitHubOAuthService(
            AppProperties appProperties,
            GitHubConnectionRepository connectionRepository,
            GitHubOAuthStateRepository oauthStateRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            UserService userService,
            UserRepository userRepository,
            RepositoryService repositoryService,
            GitHubIntegrationClient gitHubClient,
            TokenEncryptionService tokenEncryptionService,
            ActivityLogService activityLogService,
            PlatformTransactionManager transactionManager
    ) {
        this.appProperties = appProperties;
        this.connectionRepository = connectionRepository;
        this.oauthStateRepository = oauthStateRepository;
        this.repositoryEntityRepository = repositoryEntityRepository;
        this.userService = userService;
        this.userRepository = userRepository;
        this.repositoryService = repositoryService;
        this.gitHubClient = gitHubClient;
        this.tokenEncryptionService = tokenEncryptionService;
        this.activityLogService = activityLogService;
        if (transactionManager != null) {
            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = template;
        } else {
            this.requiresNewTx = null;
        }
    }

    @Transactional
    public GitHubAuthorizeResponse createAuthorizationUrl() {
        boolean configured = isOAuthConfigured();
        String stateToken = UUID.randomUUID().toString();
        Long userId = SecurityUtils.getCurrentUserId();
        User user = userService.findUserOrThrow(userId);

        // Clean up expired or already-used states before issuing a new one-time state token
        oauthStateRepository.deleteByExpiresAtBeforeOrUsedTrue(Instant.now());

        GitHubOAuthState oauthState = new GitHubOAuthState();
        oauthState.setStateToken(stateToken);
        oauthState.setUser(user);
        oauthState.setExpiresAt(Instant.now().plusSeconds(600));
        oauthState.setUsed(false);
        oauthStateRepository.save(oauthState);

        if (!configured) {
            return new GitHubAuthorizeResponse(null, stateToken, false);
        }

        String authorizeUrl = UriComponentsBuilder
            .fromHttpUrl(appProperties.getGithub().getOauthBaseUrl() + "/login/oauth/authorize")
            .queryParam("client_id", appProperties.getGithub().getClientId())
            .queryParam("redirect_uri", appProperties.getGithub().getRedirectUri())
            .queryParam("scope", "repo read:user user:email")
            .queryParam("state", stateToken)
            .toUriString();

        return new GitHubAuthorizeResponse(authorizeUrl, stateToken, true);
    }

    public GitHubConnectionStatusResponse completeOAuthCallback(GitHubOAuthCallbackRequest request) {
        Long currentUserId = SecurityUtils.getCurrentUserId();

        // Commit single-use state consumption before calling GitHub so failed exchanges cannot replay state
        runInRequiresNewTx(() -> {
            GitHubOAuthState stateRecord = oauthStateRepository.findByStateToken(request.state())
                .orElseThrow(() -> new BadRequestException("Invalid or unknown GitHub OAuth state parameter"));

            if (stateRecord.isUsed()) {
                throw new BadRequestException("GitHub OAuth state parameter has already been used");
            }
            if (stateRecord.getExpiresAt().isBefore(Instant.now())) {
                throw new BadRequestException("GitHub OAuth state parameter has expired");
            }
            if (!stateRecord.getUser().getId().equals(currentUserId)) {
                throw new BadRequestException("GitHub OAuth state parameter does not match current user");
            }

            stateRecord.setUsed(true);
            oauthStateRepository.save(stateRecord);
            return null;
        });

        GitHubIntegrationClient.OAuthTokenExchangeResult tokenResult = gitHubClient.exchangeCodeForToken(request.code());
        GitHubIntegrationClient.GitHubUserProfile ghUser = gitHubClient.fetchAuthenticatedUser(tokenResult.accessToken());

        return runInRequiresNewTx(() -> {
            User user = userService.findUserOrThrow(currentUserId);
            GitHubConnection connection = connectionRepository.findByUserId(currentUserId)
                .orElseGet(GitHubConnection::new);

            connection.setUser(user);
            connection.setGithubUserId(ghUser.id());
            connection.setGithubLogin(ghUser.login());
            connection.setAvatarUrl(ghUser.avatarUrl());
            connection.setEncryptedAccessToken(tokenEncryptionService.encrypt(tokenResult.accessToken()));
            connection.setTokenScope(tokenResult.scope());
            connection.setConnectedAt(Instant.now());

            GitHubConnection saved = connectionRepository.save(connection);

            if (!StringUtils.hasText(user.getGithubUsername())
                    && !userRepository.existsByGithubUsernameIgnoreCase(ghUser.login())) {
                user.setGithubUsername(ghUser.login());
                userRepository.save(user);
            }

            activityLogService.record(null, user, "GITHUB_OAUTH", saved.getId(), "GITHUB_CONNECTED",
                "Connected GitHub OAuth account @" + saved.getGithubLogin(), null);

            return toStatusResponse(saved, tokenResult.accessToken());
        });
    }

    @Transactional(readOnly = true)
    public GitHubConnectionStatusResponse getConnectionStatus() {
        Long userId = SecurityUtils.getCurrentUserId();
        return connectionRepository.findByUserId(userId)
            .map(conn -> {
                String decryptedToken = tokenEncryptionService.decrypt(conn.getEncryptedAccessToken());
                return toStatusResponse(conn, decryptedToken);
            })
            .orElseGet(() -> new GitHubConnectionStatusResponse(
                false, null, null, null, null, isOAuthConfigured(), toRateLimitDto(gitHubClient.getLastRateLimit(null))
            ));
    }

    @Transactional
    public void disconnect() {
        Long userId = SecurityUtils.getCurrentUserId();
        connectionRepository.deleteByUserId(userId);
    }

    @Transactional(readOnly = true)
    public GitHubRemoteRepoPageResponse listRemoteRepositories(String query, int page, int perPage) {
        Long userId = SecurityUtils.getCurrentUserId();
        String token = connectionRepository.findByUserId(userId)
            .map(c -> tokenEncryptionService.decrypt(c.getEncryptedAccessToken()))
            .orElse(null);

        Set<String> importedFullNames = new HashSet<>(repositoryEntityRepository.findAllFullNamesLowerCase());

        return gitHubClient.fetchRemoteRepositories(token, query, page, perPage, importedFullNames);
    }

    public RepositoryResponse importRepository(GitHubImportRepositoryRequest request) {
        String fullName = request.fullName().trim();
        String name = fullName.contains("/") ? fullName.substring(fullName.indexOf('/') + 1) : fullName;
        String repoUrl = "https://github.com/" + fullName;

        RepositoryResponse created = repositoryService.addRepository(new RepositoryRequest(
            request.projectId(),
            name,
            fullName,
            GitProvider.GITHUB,
            repoUrl,
            "main",
            null,
            null,
            false
        ));

        if (!Boolean.FALSE.equals(request.syncImmediately())) {
            return repositoryService.syncRepository(created.id());
        }
        return created;
    }

    private <T> T runInRequiresNewTx(Supplier<T> action) {
        if (requiresNewTx != null) {
            return requiresNewTx.execute(status -> action.get());
        }
        return action.get();
    }

    private GitHubConnectionStatusResponse toStatusResponse(GitHubConnection conn, String accessToken) {
        return new GitHubConnectionStatusResponse(
            true,
            conn.getGithubLogin(),
            conn.getAvatarUrl(),
            conn.getTokenScope(),
            conn.getConnectedAt(),
            isOAuthConfigured(),
            toRateLimitDto(gitHubClient.getLastRateLimit(accessToken))
        );
    }

    private GitHubConnectionStatusResponse.GitHubRateLimitResponse toRateLimitDto(GitHubSyncSnapshot.GitHubRateLimitInfo info) {
        if (info == null) {
            return null;
        }
        return new GitHubConnectionStatusResponse.GitHubRateLimitResponse(
            info.limit(), info.remaining(), info.resetAt()
        );
    }

    private boolean isOAuthConfigured() {
        return StringUtils.hasText(appProperties.getGithub().getClientId())
            && StringUtils.hasText(appProperties.getGithub().getClientSecret());
    }
}
