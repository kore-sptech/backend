package kore.notification.application.useCases;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import kore.notification.application.repositories.INotificationRepository;
import kore.notification.entities.Notification;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ManageNotificationsUseCase {

    private final INotificationRepository notificationRepository;

    public List<Notification> listForUser(Long userId) {
        return notificationRepository.findByUserId(userId);
    }

    public Optional<Notification> markAsRead(Long id, Long userId) {
        return notificationRepository.findByIdAndUserId(id, userId).map(notification -> {
            notification.setRead(true);
            return notificationRepository.save(notification);
        });
    }

    public Optional<Notification> ignore(Long id, Long userId) {
        return markAsRead(id, userId);
    }
}
