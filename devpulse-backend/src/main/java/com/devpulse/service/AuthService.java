package com.devpulse.service;

import com.devpulse.dto.request.LoginRequest;
import com.devpulse.dto.request.RegisterRequest;
import com.devpulse.dto.response.AuthResponse;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.entity.enums.SecurityEventType;
import com.devpulse.entity.enums.SecuritySeverity;
import com.devpulse.exception.DuplicateResourceException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.exception.TooManyRequestsException;
import com.devpulse.mapper.UserMapper;
import com.devpulse.repository.RoleRepository;
import com.devpulse.repository.UserRepository;
import com.devpulse.security.CustomUserDetails;
import com.devpulse.security.JwtTokenProvider;
import com.devpulse.security.LoginRateLimiter;
import com.devpulse.security.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Set;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider jwtTokenProvider;
    private final UserMapper userMapper;
    private final ActivityLogService activityLogService;
    private final LoginRateLimiter loginRateLimiter;
    private final SecurityMonitoringService securityMonitoringService;

    public AuthService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtTokenProvider jwtTokenProvider,
            UserMapper userMapper,
            ActivityLogService activityLogService,
            LoginRateLimiter loginRateLimiter
    ) {
        this(userRepository, roleRepository, passwordEncoder, authenticationManager,
            jwtTokenProvider, userMapper, activityLogService, loginRateLimiter, null);
    }

    @Autowired
    public AuthService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtTokenProvider jwtTokenProvider,
            UserMapper userMapper,
            ActivityLogService activityLogService,
            LoginRateLimiter loginRateLimiter,
            SecurityMonitoringService securityMonitoringService
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtTokenProvider = jwtTokenProvider;
        this.userMapper = userMapper;
        this.activityLogService = activityLogService;
        this.loginRateLimiter = loginRateLimiter;
        this.securityMonitoringService = securityMonitoringService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedUsername = request.username().trim();
        String normalizedEmail = request.email().trim().toLowerCase();

        if (userRepository.existsByUsernameIgnoreCase(normalizedUsername)) {
            throw new DuplicateResourceException("Username '" + normalizedUsername + "' is already taken");
        }
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DuplicateResourceException("Email '" + normalizedEmail + "' is already registered");
        }
        if (StringUtils.hasText(request.githubUsername())
                && userRepository.existsByGithubUsernameIgnoreCase(request.githubUsername().trim())) {
            throw new DuplicateResourceException("GitHub username '" + request.githubUsername().trim() + "' is already linked");
        }

        Role developerRole = roleRepository.findByName(RoleName.DEVELOPER)
            .orElseThrow(() -> new ResourceNotFoundException("Default role DEVELOPER not found in database"));

        User user = new User();
        user.setUsername(normalizedUsername);
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setJobTitle(StringUtils.hasText(request.jobTitle()) ? request.jobTitle().trim() : null);
        user.setGithubUsername(StringUtils.hasText(request.githubUsername()) ? request.githubUsername().trim() : null);
        user.setActive(true);
        user.setRoles(Set.of(developerRole));

        User saved = userRepository.save(user);
        activityLogService.record(
            null,
            saved,
            "USER",
            saved.getId(),
            "USER_REGISTERED",
            "Registered new user account: " + saved.getUsername(),
            null
        );

        CustomUserDetails userDetails = new CustomUserDetails(saved);
        String token = jwtTokenProvider.generateToken(userDetails);
        if (securityMonitoringService != null) {
            securityMonitoringService.recordAdminOrConfigEvent(
                SecurityEventType.USER_REGISTERED,
                SecuritySeverity.INFO,
                saved.getId(),
                saved.getUsername(),
                "/api/v1/auth/register",
                "Registered new account @" + saved.getUsername(),
                null
            );
        }
        return new AuthResponse(token, "Bearer", jwtTokenProvider.getExpirationMs(), userMapper.toResponse(saved));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        return login(request, "unknown");
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request, String clientIp) {
        String safeIp = StringUtils.hasText(clientIp) ? clientIp : "unknown";
        String normalizedId = request.identifier().trim().toLowerCase();
        String rateKey = safeIp + "|" + normalizedId;
        try {
            loginRateLimiter.checkAllowed(rateKey);
        } catch (TooManyRequestsException ex) {
            if (securityMonitoringService != null) {
                securityMonitoringService.recordLoginRateLimited(normalizedId, safeIp);
            }
            throw ex;
        }

        try {
            Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.identifier().trim(), request.password())
            );

            loginRateLimiter.recordSuccess(rateKey);
            CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
            User user = userRepository.findById(userDetails.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));

            String token = jwtTokenProvider.generateToken(userDetails);
            if (securityMonitoringService != null) {
                securityMonitoringService.recordLoginSuccess(user.getId(), user.getUsername(), safeIp);
            }
            return new AuthResponse(token, "Bearer", jwtTokenProvider.getExpirationMs(), userMapper.toResponse(user));
        } catch (AuthenticationException ex) {
            loginRateLimiter.recordFailure(rateKey);
            if (securityMonitoringService != null) {
                securityMonitoringService.recordLoginFailure(normalizedId, safeIp, ex.getClass().getSimpleName());
            }
            // Always throw generic BadCredentialsException so user enumeration is impossible
            throw new BadCredentialsException("Invalid username/email or password");
        }
    }

    public void logout(String clientIp) {
        Long userId = null;
        String username = null;
        try {
            userId = SecurityUtils.getCurrentUserId();
            username = SecurityUtils.getCurrentUsername();
        } catch (RuntimeException ignored) {
        }
        if (securityMonitoringService != null && userId != null) {
            securityMonitoringService.recordLogout(userId, username, clientIp);
        }
    }
}
