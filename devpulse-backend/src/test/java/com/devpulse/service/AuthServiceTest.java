package com.devpulse.service;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.request.LoginRequest;
import com.devpulse.dto.request.RegisterRequest;
import com.devpulse.dto.response.AuthResponse;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.exception.DuplicateResourceException;
import com.devpulse.exception.TooManyRequestsException;
import com.devpulse.mapper.UserMapper;
import com.devpulse.repository.RoleRepository;
import com.devpulse.repository.UserRepository;
import com.devpulse.security.CustomUserDetails;
import com.devpulse.security.JwtTokenProvider;
import com.devpulse.security.LoginRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private JwtTokenProvider jwtTokenProvider;
    @Mock
    private ActivityLogService activityLogService;

    private LoginRateLimiter loginRateLimiter;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getSecurity().getLoginRateLimit().setMaxAttempts(3);
        props.getSecurity().getLoginRateLimit().setWindowSeconds(300);
        loginRateLimiter = new LoginRateLimiter(props);

        authService = new AuthService(
            userRepository,
            roleRepository,
            passwordEncoder,
            authenticationManager,
            jwtTokenProvider,
            new UserMapper(),
            activityLogService,
            loginRateLimiter
        );
    }

    @Test
    void register_ShouldCreateUserHashPasswordAndReturnJwtToken() {
        RegisterRequest request = new RegisterRequest(
            "alice.dev",
            "Alice@DevPulse.io",
            "StrongPass123!",
            "Alice Johnson",
            "Senior Backend Engineer",
            "alice-gh"
        );
        Role devRole = new Role(RoleName.DEVELOPER, "Developer");
        devRole.setId(3L);

        when(userRepository.existsByUsernameIgnoreCase("alice.dev")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("alice@devpulse.io")).thenReturn(false);
        when(userRepository.existsByGithubUsernameIgnoreCase("alice-gh")).thenReturn(false);
        when(roleRepository.findByName(RoleName.DEVELOPER)).thenReturn(Optional.of(devRole));
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("$2a$12$hashed");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.setId(10L);
            return u;
        });
        when(jwtTokenProvider.generateToken(any(CustomUserDetails.class))).thenReturn("jwt-access-token");
        when(jwtTokenProvider.getExpirationMs()).thenReturn(86400000L);

        AuthResponse response = authService.register(request);

        assertNotNull(response);
        assertEquals("jwt-access-token", response.accessToken());
        assertEquals("Bearer", response.tokenType());
        assertEquals("alice.dev", response.user().username());
        assertEquals("alice@devpulse.io", response.user().email());
        assertTrue(response.user().roles().contains(RoleName.DEVELOPER));
        verify(passwordEncoder).encode("StrongPass123!");
        verify(activityLogService).record(isNull(), any(User.class), eq("USER"), eq(10L), eq("USER_REGISTERED"), anyString(), isNull());
    }

    @Test
    void register_ShouldThrowDuplicateResource_WhenEmailExists() {
        RegisterRequest request = new RegisterRequest(
            "alice.dev", "alice@devpulse.io", "StrongPass123!", "Alice Johnson", null, null
        );
        when(userRepository.existsByUsernameIgnoreCase("alice.dev")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("alice@devpulse.io")).thenReturn(true);

        assertThrows(DuplicateResourceException.class, () -> authService.register(request));
        verify(userRepository, never()).save(any());
    }

    @Test
    void login_ShouldAuthenticateAndReturnJwtToken() {
        User user = new User();
        user.setId(10L);
        user.setUsername("alice.dev");
        user.setEmail("alice@devpulse.io");
        user.setFullName("Alice Johnson");
        user.setPasswordHash("$2a$12$hashed");
        user.setActive(true);
        user.setRoles(Set.of(new Role(RoleName.DEVELOPER, "Developer")));

        CustomUserDetails principal = new CustomUserDetails(user);
        Authentication auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class))).thenReturn(auth);
        when(userRepository.findById(10L)).thenReturn(Optional.of(user));
        when(jwtTokenProvider.generateToken(principal)).thenReturn("jwt-login-token");
        when(jwtTokenProvider.getExpirationMs()).thenReturn(86400000L);

        AuthResponse response = authService.login(new LoginRequest("alice@devpulse.io", "StrongPass123!"), "127.0.0.1");

        assertEquals("jwt-login-token", response.accessToken());
        assertEquals(10L, response.user().id());
    }

    @Test
    void login_ShouldRateLimitAfterRepeatedFailuresAndHideAccountExistence() {
        when(authenticationManager.authenticate(any()))
            .thenThrow(new BadCredentialsException("Bad credentials"));

        LoginRequest req = new LoginRequest("alice.dev", "wrongpass");
        for (int i = 0; i < 3; i++) {
            BadCredentialsException ex = assertThrows(BadCredentialsException.class, () -> authService.login(req, "10.0.0.5"));
            assertEquals("Invalid username/email or password", ex.getMessage());
        }

        assertThrows(TooManyRequestsException.class, () -> authService.login(req, "10.0.0.5"));
    }
}
