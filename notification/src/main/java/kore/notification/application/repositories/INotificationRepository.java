package kore.notification.application.repositories;

import java.util.List;
import java.util.Optional;

import kore.notification.entities.Notification;

public interface INotificationRepository extends ISaveEntityRepository<Notification> {

    boolean existsBySourceEventId(String sourceEventId);

    List<Notification> findByUserId(Long userId);

    Optional<Notification> findByIdAndUserId(Long id, Long userId);
}
