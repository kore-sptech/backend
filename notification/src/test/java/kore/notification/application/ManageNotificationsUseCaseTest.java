package kore.notification.application;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import kore.notification.application.repositories.INotificationRepository;
import kore.notification.application.useCases.ManageNotificationsUseCase;
import kore.notification.entities.Notification;

class ManageNotificationsUseCaseTest {

    private final INotificationRepository repository = mock(INotificationRepository.class);
    private final ManageNotificationsUseCase useCase = new ManageNotificationsUseCase(repository);

    @Test
    void onlyLooksUpNotificationsOwnedByTheAuthenticatedUser() {
        when(repository.findByIdAndUserId(12L, 7L)).thenReturn(Optional.empty());

        assertTrue(useCase.markAsRead(12L, 7L).isEmpty());

        verify(repository).findByIdAndUserId(12L, 7L);
    }

    @Test
    void marksOwnedNotificationAsRead() {
        Notification notification = new Notification();
        when(repository.findByIdAndUserId(12L, 7L)).thenReturn(Optional.of(notification));
        when(repository.save(notification)).thenReturn(notification);

        useCase.markAsRead(12L, 7L);

        assertTrue(notification.isRead());
        verify(repository).save(notification);
    }
}
