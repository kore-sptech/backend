package kore.notification.adapters.repositories;

import org.springframework.data.jpa.repository.JpaRepository;

import kore.notification.adapters.entities.JpaNotificationEntity;

import java.util.List;
import java.util.Optional;

public interface JpaNotificationRepository extends JpaRepository<JpaNotificationEntity, Long> {

    boolean existsBySourceEventId(String sourceEventId);

    List<JpaNotificationEntity> findByUserIdOrderByCreatedAtDesc(Long userId);

    Optional<JpaNotificationEntity> findByIdAndUserId(Long id, Long userId);
}
