package com.devpulse.mapper;

import com.devpulse.dto.response.NotificationResponse;
import com.devpulse.entity.Notification;
import org.springframework.stereotype.Component;

@Component
public class NotificationMapper {

    public NotificationResponse toResponse(Notification notification) {
        return new NotificationResponse(
            notification.getId(),
            notification.getProject() != null ? notification.getProject().getId() : null,
            notification.getProject() != null ? notification.getProject().getProjectKey() : null,
            notification.getType(),
            notification.getSeverity(),
            notification.getTitle(),
            notification.getMessage(),
            notification.getEntityType(),
            notification.getEntityId(),
            notification.getActionUrl(),
            notification.isRead(),
            notification.getReadAt(),
            notification.isDismissed(),
            notification.getCreatedAt()
        );
    }
}
