package com.devpulse.security;

import com.devpulse.exception.ApiErrorResponse;
import com.devpulse.service.ActivityLogService;
import com.devpulse.service.SecurityMonitoringService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;

@Component
public class CustomAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;
    private final ActivityLogService activityLogService;

    @Autowired(required = false)
    private SecurityMonitoringService securityMonitoringService;

    public CustomAccessDeniedHandler(ObjectMapper objectMapper) {
        this(objectMapper, null);
    }

    @Autowired
    public CustomAccessDeniedHandler(ObjectMapper objectMapper, ActivityLogService activityLogService) {
        this.objectMapper = objectMapper;
        this.activityLogService = activityLogService;
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException
    ) throws IOException {
        if (activityLogService != null) {
            try {
                Long actorId = null;
                try {
                    actorId = SecurityUtils.getCurrentUserId();
                } catch (RuntimeException ignored) {
                }
                String uri = request.getRequestURI();
                activityLogService.recordSecurityEvent(
                    null,
                    actorId,
                    "SECURITY",
                    actorId,
                    "UNAUTHORIZED_ACCESS",
                    "Blocked " + request.getMethod() + " " + uri + ": insufficient privileges",
                    "{\"path\":\"" + uri.replace("\"", "") + "\",\"method\":\"" + request.getMethod() + "\"}"
                );
            } catch (RuntimeException ignored) {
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
                "Insufficient privileges"
            );
        }
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiErrorResponse error = new ApiErrorResponse(
            Instant.now(),
            HttpStatus.FORBIDDEN.value(),
            HttpStatus.FORBIDDEN.getReasonPhrase(),
            "You do not have permission to perform this action.",
            request.getRequestURI(),
            null
        );
        objectMapper.writeValue(response.getOutputStream(), error);
    }
}
