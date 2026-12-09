package kore.backend.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import kore.backend.messaging.NotificationMessage;
import kore.backend.messaging.NotificationOutboxService;
import kore.backend.model.Item;
import kore.backend.model.Produto;
import kore.backend.repository.ItemRepository;

class EstoqueValidadeSchedulerTest {

    private ItemRepository itemRepository;
    private NotificationOutboxService outboxService;
    private EstoqueValidadeScheduler scheduler;

    @BeforeEach
    void setUp() {
        itemRepository = mock(ItemRepository.class);
        outboxService = mock(NotificationOutboxService.class);
        scheduler = new EstoqueValidadeScheduler(itemRepository, outboxService);
        ReflectionTestUtils.setField(scheduler, "stockRoutingKey", "notification.stock.below-threshold");
    }

    @Test
    void publishesExpiredStockWithCriticalLevelAndProductOwner() {
        Produto produto = new Produto();
        produto.setId(5L);
        produto.setNome("Insumo");
        produto.setFkUsuario(8L);
        Item vencido = new Item();
        vencido.setProduto(produto);
        vencido.setDataValidade(LocalDateTime.now().minusDays(1));

        when(itemRepository.findByDataValidadeBetweenAndSeAtivo(any(), any(), eq(true)))
                .thenReturn(List.of());
        when(itemRepository.findByDataValidadeBeforeAndSeAtivo(any(), eq(true)))
                .thenReturn(List.of(vencido));

        scheduler.verificarValidadeEstoque();

        ArgumentCaptor<NotificationMessage> event = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(outboxService).enqueue(event.capture(), eq("notification.stock.below-threshold"));
        assertEquals("ITEM_EXPIRED_ACTIVE", event.getValue().eventType());
        assertEquals("CRITICAL", event.getValue().level());
        assertEquals(8L, event.getValue().userId());
        assertEquals("STOCK", event.getValue().entidadeTipo());
        assertEquals(5L, event.getValue().entidadeId());
    }
}
