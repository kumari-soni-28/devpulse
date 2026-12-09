package com.devpulse.service;

import com.devpulse.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NotificationScheduler {

    private static final Logger log = LoggerFactory.getLogger(NotificationScheduler.class);

    private final AppProperties appProperties;
    private final NotificationService notificationService;

    public NotificationScheduler(AppProperties appProperties, NotificationService notificationService) {
        this.appProperties = appProperties;
        this.notificationService = notificationService;
    }

    @Scheduled(fixedDelayString = "${devpulse.notifications.overdue-scan-interval-ms:1800000}", initialDelay = 90000)
    public void notifyOverdueTasksScheduled() {
        if (!appProperties.getNotifications().isOverdueScanEnabled()) {
            return;
        }
        try {
            int created = notificationService.scanAndNotifyOverdueTasks();
            if (created > 0) {
                log.info("Generated {} overdue task notification(s)", created);
            }
        } catch (RuntimeException ex) {
            log.warn("Scheduled overdue task notification scan failed: {}", ex.getMessage());
        }
    }
}
