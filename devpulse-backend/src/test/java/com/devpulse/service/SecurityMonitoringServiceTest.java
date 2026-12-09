package com.devpulse.service;

import com.devpulse.config.AppProperties;
import com.devpulse.entity.SecurityAlert;
import com.devpulse.entity.SecurityEvent;
import com.devpulse.entity.enums.SecurityAlertStatus;
import com.devpulse.entity.enums.SecurityEventType;
import com.devpulse.entity.enums.SecuritySeverity;
import com.devpulse.integration.ai.SecretRedactor;
import com.devpulse.repository.SecurityAlertRepository;
import com.devpulse.repository.SecurityEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SecurityMonitoringServiceTest {

    @Mock private SecurityEventRepository eventRepository;
    @Mock private SecurityAlertRepository alertRepository;

    private SecurityMonitoringService service;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getSecurityMonitoring().setFailedLoginAlertThreshold(3);
        props.getSecurityMonitoring().setFailedLoginWindowSeconds(300L);
        props.getSecurityMonitoring().setAlertDedupWindowSeconds(900L);
        props.getSecurityMonitoring().setRetentionDays(90);

        service = new SecurityMonitoringService(eventRepository, alertRepository, props, new SecretRedactor());
    }

    @Test
    void recordLoginFailure_BelowThreshold_ShouldLogFailureWithoutCreatingAlert() {
        when(eventRepository.countByEventTypeAndSourceIpAndOccurredAtAfter(
            eq(SecurityEventType.LOGIN_FAILURE), eq("203.0.113.10"), any(Instant.class))
        ).thenReturn(2L);

        service.recordLoginFailure("alice", "203.0.113.10", "BadCredentialsException");

        verify(eventRepository, times(1)).save(any(SecurityEvent.class));
        verifyNoInteractions(alertRepository);
    }

    @Test
    void recordLoginFailure_CrossingThreshold_ShouldRaiseSingleDeduplicatedAlertAndUpdateOnRepeat() {
        when(eventRepository.countByEventTypeAndSourceIpAndOccurredAtAfter(
            eq(SecurityEventType.LOGIN_FAILURE), eq("203.0.113.20"), any(Instant.class))
        ).thenReturn(3L, 4L);

        when(alertRepository.findFirstByDedupKeyAndStatusInAndDetectedAtAfterOrderByDetectedAtDesc(
            eq("FAILED_LOGIN_BURST:203.0.113.20"), anyList(), any(Instant.class))
        ).thenReturn(Optional.empty());

        // 3rd attempt -> creates 1 new SecurityAlert + 1 SUSPICIOUS_ACTIVITY SecurityEvent
        service.recordLoginFailure("bob", "203.0.113.20", "BadCredentialsException");

        ArgumentCaptor<SecurityAlert> alertCaptor = ArgumentCaptor.forClass(SecurityAlert.class);
        verify(alertRepository, times(1)).save(alertCaptor.capture());
        SecurityAlert created = alertCaptor.getValue();
        assertEquals("REPEATED_FAILED_LOGINS", created.getAlertType());
        assertEquals(SecuritySeverity.HIGH, created.getSeverity());
        assertEquals(3, created.getAttemptCount());

        // 4th attempt inside dedup window -> updates existing alert instead of creating duplicate
        when(alertRepository.findFirstByDedupKeyAndStatusInAndDetectedAtAfterOrderByDetectedAtDesc(
            eq("FAILED_LOGIN_BURST:203.0.113.20"), anyList(), any(Instant.class))
        ).thenReturn(Optional.of(created));

        service.recordLoginFailure("bob", "203.0.113.20", "BadCredentialsException");
        verify(alertRepository, times(2)).save(created);
        assertEquals(4, created.getAttemptCount());
    }

    @Test
    void recordAdminOrConfigEvent_ShouldRedactAnyEmbeddedSecretBeforePersisting() {
        service.recordAdminOrConfigEvent(
            SecurityEventType.CONFIG_CHANGED,
            SecuritySeverity.MEDIUM,
            1L,
            "admin.user",
            "integration:DP",
            "Updated config with token Bearer eyJhbGciOiJIUzI1NiJ9.payload123456.sig123456",
            "{\"token\":\"ghp_1234567890abcdefghijklmnop\"}"
        );

        ArgumentCaptor<SecurityEvent> captor = ArgumentCaptor.forClass(SecurityEvent.class);
        verify(eventRepository).save(captor.capture());
        SecurityEvent saved = captor.getValue();
        assertFalse(saved.getSummary().contains("eyJhbGciOiJIUzI1NiJ9"));
        assertFalse(saved.getMetadataJson().contains("ghp_1234567890"));
        assertTrue(saved.getSummary().contains("[REDACTED_SECRET]"));
    }

    @Test
    void retentionPolicy_ShouldPurgeOnlyOldEvents() {
        when(eventRepository.purgeOlderThan(any(Instant.class))).thenReturn(12);
        int deleted = service.applyRetentionPolicy();
        assertEquals(12, deleted);
        verify(eventRepository).purgeOlderThan(any(Instant.class));
    }
}
