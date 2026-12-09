package kore.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import kore.notification.application.repositories.INotificationRepository;
import kore.notification.entities.Notification;
import kore.notification.entities.valueObject.NotificationLevel;
import kore.notification.entities.valueObject.NotificationType;

@SpringBootTest
class NotificationApplicationTests {

	@Autowired
	private INotificationRepository notificationRepository;

	@Test
	void contextLoads() {
	}

	@Test
	void notificationMetadataIsPersistedAndScopedToItsOwner() {
		Notification notification = notificationRepository.save(new Notification(
				"Estoque crítico",
				"Há itens vencidos.",
				NotificationType.STOCK,
				NotificationLevel.CRITICAL,
				"expired-test:" + System.nanoTime(),
				42L,
				"ITEM_EXPIRED_ACTIVE",
				"STOCK",
				8L,
				"REGISTRAR_PRODUTO"));

		assertEquals(1, notificationRepository.findByUserId(42L).size());
		assertTrue(notificationRepository.findByUserId(43L).isEmpty());
		assertEquals(8L, notificationRepository.findByIdAndUserId(notification.getId(), 42L).orElseThrow().getEntityId());
	}
}
