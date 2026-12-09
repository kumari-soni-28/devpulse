package com.devpulse.controller;

import com.devpulse.config.AppProperties;
import com.devpulse.dto.request.LoginRequest;
import com.devpulse.dto.request.RegisterRequest;
import com.devpulse.dto.response.AuthResponse;
import com.devpulse.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final AppProperties appProperties;

    public AuthController(AuthService authService, AppProperties appProperties) {
        this.authService = authService;
        this.appProperties = appProperties;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(authService.login(request, resolveClientIp(httpRequest)));
    }

    @PostMapping("/logout")
    public ResponseEntity<java.util.Map<String, String>> logout(HttpServletRequest httpRequest) {
        authService.logout(resolveClientIp(httpRequest));
        return ResponseEntity.ok(java.util.Map.of("message", "Session closed"));
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (appProperties.getSecurity().getLoginRateLimit().isTrustProxyHeaders()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (StringUtils.hasText(forwarded)) {
                String candidate = forwarded.split(",")[0].trim();
                if (StringUtils.hasText(candidate) && candidate.length() <= 64) {
                    return candidate;
                }
            }
        }
        return request.getRemoteAddr();
    }
}
