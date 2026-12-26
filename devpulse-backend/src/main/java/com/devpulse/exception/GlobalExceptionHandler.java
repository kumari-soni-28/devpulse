package com.devpulse.exception;

import com.devpulse.security.SecurityUtils;
import com.devpulse.service.ActivityLogService;
import com.devpulse.service.SecurityMonitoringService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @Autowired(required = false)
    private ActivityLogService activityLogService;

    @Autowired(required = false)
    private SecurityMonitoringService securityMonitoringService;

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), request, null);
    }

    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<ApiErrorResponse> handleConflict(DuplicateResourceException ex, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), request, null);
    }

    @ExceptionHandler({BadRequestException.class, IllegalArgumentException.class})
    public ResponseEntity<ApiErrorResponse> handleBadRequest(RuntimeException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), request, null);
    }

    @ExceptionHandler({UnauthorizedException.class, BadCredentialsException.class, AuthenticationException.class})
    public ResponseEntity<ApiErrorResponse> handleUnauthorized(Exception ex, HttpServletRequest request) {
        String message = ex instanceof BadCredentialsException ? "Invalid username/email or password" : ex.getMessage();
        return build(HttpStatus.UNAUTHORIZED, message, request, null);
    }

    @ExceptionHandler({ForbiddenOperationException.class, AccessDeniedException.class})
    public ResponseEntity<ApiErrorResponse> handleForbidden(Exception ex, HttpServletRequest request) {
        if (activityLogService != null) {
            try {
                Long actorId = null;
                try {
                    actorId = SecurityUtils.getCurrentUserId();
                } catch (RuntimeException ignored) {
                }
                String uri = request.getRequestURI();
                String safeReason = ex.getMessage() != null ? ex.getMessage().replaceAll("[\\r\\n\\t]+", " ") : "Access denied";
                activityLogService.recordSecurityEvent(
                    null,
                    actorId,
                    "SECURITY",
                    actorId,
                    "UNAUTHORIZED_ACCESS",
                    "Blocked " + request.getMethod() + " " + uri + ": " + safeReason,
                    "{\"path\":\"" + uri.replace("\"", "") + "\",\"method\":\"" + request.getMethod() + "\"}"
                );
            } catch (RuntimeException auditEx) {
                log.debug("Unable to persist security audit log: {}", auditEx.getMessage());
            }
        }
        if (securityMonitoringService != null) {
            Long actorId = null;
            String actorUsername = null;
            try {
                actorId = SecurityUtils.getCurrentUserId();
                actorUsername = SecurityUtils.getCurrentUsername();
            } catch (RuntimeException ignored) {
            }
            securityMonitoringService.recordUnauthorizedAccess(
                actorId,
                actorUsername,
                request.getRemoteAddr(),
                request.getMethod(),
                request.getRequestURI(),
                ex.getMessage()
            );
        }
        return build(HttpStatus.FORBIDDEN, ex.getMessage(), request, null);
    }

    @ExceptionHandler(GitHubRateLimitException.class)
    public ResponseEntity<ApiErrorResponse> handleGitHubRateLimit(GitHubRateLimitException ex, HttpServletRequest request) {
        log.warn("GitHub rate limit hit at {}: {}", request.getRequestURI(), ex.getMessage());
        return buildRateLimitResponse(ex.getMessage(), ex.getRetryAt(), request);
    }

    @ExceptionHandler(GitHubPartialSyncException.class)
    public ResponseEntity<ApiErrorResponse> handleGitHubPartialSync(GitHubPartialSyncException ex, HttpServletRequest request) {
        log.warn("GitHub partial sync failure at {}: {}", request.getRequestURI(), ex.getMessage());
        if (ex.isRateLimited()) {
            return buildRateLimitResponse(ex.getMessage(), ex.getRetryAt(), request);
        }
        return build(HttpStatus.BAD_GATEWAY, ex.getMessage(), request, null);
    }

    @ExceptionHandler(ExternalIntegrationException.class)
    public ResponseEntity<ApiErrorResponse> handleExternalIntegration(ExternalIntegrationException ex, HttpServletRequest request) {
        log.warn("External integration error at {}: {}", request.getRequestURI(), ex.getMessage());
        return build(HttpStatus.BAD_GATEWAY, ex.getMessage(), request, null);
    }

    @ExceptionHandler(AiProviderUnavailableException.class)
    public ResponseEntity<ApiErrorResponse> handleAiUnavailable(AiProviderUnavailableException ex, HttpServletRequest request) {
        log.warn("AI provider unavailable at {}: {}", request.getRequestURI(), ex.getMessage());
        return build(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage(), request, null);
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ApiErrorResponse> handleTooManyRequests(TooManyRequestsException ex, HttpServletRequest request) {
        return buildRateLimitResponse(ex.getMessage(), ex.getRetryAfterAt(), request);
    }

    private ResponseEntity<ApiErrorResponse> buildRateLimitResponse(
            String message,
            Instant retryAt,
            HttpServletRequest request
    ) {
        ApiErrorResponse body = new ApiErrorResponse(
            Instant.now(),
            HttpStatus.TOO_MANY_REQUESTS.value(),
            HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase(),
            message,
            request.getRequestURI(),
            null
        );
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS);
        if (retryAt != null) {
            long delaySeconds = Math.max(1L, java.time.Duration.between(Instant.now(), retryAt).getSeconds());
            builder.header("Retry-After", String.valueOf(delaySeconds));
        }
        return builder.body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        return build(HttpStatus.BAD_REQUEST, "Validation failed for request payload", request, errors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getConstraintViolations().forEach(v -> errors.put(v.getPropertyPath().toString(), v.getMessage()));
        return build(HttpStatus.BAD_REQUEST, "Constraint violation in request parameters", request, errors);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiErrorResponse> handleMalformedRequest(Exception ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "Malformed request body or invalid parameter value", request, null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "Database constraint violation: duplicate or invalid reference", request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnhandled(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception at {}: {}", request.getRequestURI(), ex.getMessage(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected internal error occurred", request, null);
    }

    private ResponseEntity<ApiErrorResponse> build(
            HttpStatus status,
            String message,
            HttpServletRequest request,
            Map<String, String> validationErrors
    ) {
        ApiErrorResponse body = new ApiErrorResponse(
            Instant.now(),
            status.value(),
            status.getReasonPhrase(),
            message,
            request.getRequestURI(),
            validationErrors
        );
        return ResponseEntity.status(status).body(body);
    }
}
