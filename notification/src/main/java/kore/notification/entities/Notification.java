package kore.notification.entities;

import java.time.LocalDateTime;

import kore.notification.entities.valueObject.NotificationLevel;
import kore.notification.entities.valueObject.NotificationType;

public class Notification {
    private Long id;
    private String title;
    private String message;
    private boolean read = false;
    private String sourceEventId;
    private Long userId;
    private String eventType;
    private String entityType;
    private Long entityId;
    private String actionType;
    private NotificationType type;
    private NotificationLevel level;
    private LocalDateTime createdAt;

    public Notification() {
    }

    public Notification(String title, String message, NotificationType type, NotificationLevel level) {
        this(title, message, type, level, null);
    }

    public Notification(String title, String message, NotificationType type, NotificationLevel level,
            String sourceEventId) {
        this(title, message, type, level, sourceEventId, null, null, null, null, null);
    }

    public Notification(
            String title,
            String message,
            NotificationType type,
            NotificationLevel level,
            String sourceEventId,
            Long userId,
            String eventType,
            String entityType,
            Long entityId,
            String actionType) {
        this.title = title;
        this.message = message;
        this.type = type;
        this.level = level;
        this.read = false;
        this.sourceEventId = sourceEventId;
        this.userId = userId;
        this.eventType = eventType;
        this.entityType = entityType;
        this.entityId = entityId;
        this.actionType = actionType;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public boolean isRead() {
        return read;
    }

    public void setRead(boolean read) {
        this.read = read;
    }

    public String getSourceEventId() {
        return sourceEventId;
    }

    public void setSourceEventId(String sourceEventId) {
        this.sourceEventId = sourceEventId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getEntityType() {
        return entityType;
    }

    public void setEntityType(String entityType) {
        this.entityType = entityType;
    }

    public Long getEntityId() {
        return entityId;
    }

    public void setEntityId(Long entityId) {
        this.entityId = entityId;
    }

    public String getActionType() {
        return actionType;
    }

    public void setActionType(String actionType) {
        this.actionType = actionType;
    }

    public NotificationType getType() {
        return type;
    }

    public void setType(NotificationType type) {
        this.type = type;
    }

    public NotificationLevel getLevel() {
        return level;
    }

    public void setLevel(NotificationLevel level) {
        this.level = level;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

}
