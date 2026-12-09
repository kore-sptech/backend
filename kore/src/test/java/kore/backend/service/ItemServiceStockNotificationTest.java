package kore.backend.service;

import kore.backend.dto.ItemDTO;
import kore.backend.messaging.NotificationMessage;
import kore.backend.messaging.NotificationOutboxService;
import kore.backend.model.Agendamento;
import kore.backend.model.Item;
import kore.backend.model.Produto;
import kore.backend.model.Usuario;
import kore.backend.repository.AgendamentoRepository;
import kore.backend.repository.ItemRepository;
import kore.backend.repository.ProdutoRepository;
import kore.backend.repository.UsuarioRepository;
import kore.backend.service.validation.ItemValidationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ItemServiceStockNotificationTest {

    private ItemRepository itemRepository;
    private NotificationOutboxService outboxService;
    private ItemValidationService itemValidationService;
    private UsuarioRepository usuarioRepository;
    private TransacaoService transacaoService;
    private ItemService itemService;

    @BeforeEach
    void setUp() {
        itemRepository = mock(ItemRepository.class);
        outboxService = mock(NotificationOutboxService.class);
        itemValidationService = mock(ItemValidationService.class);
        usuarioRepository = mock(UsuarioRepository.class);
        transacaoService = mock(TransacaoService.class);
        itemService = new ItemService(
                itemRepository,
                mock(ProdutoRepository.class),
                mock(AgendamentoRepository.class),
                itemValidationService,
                outboxService,
                transacaoService,
                usuarioRepository);
        ReflectionTestUtils.setField(itemService, "stockRoutingKey", "notification.stock.below-threshold");
    }

    @Test
    void createsFinancialExpenseForStockMarkedAsPurchase() {
        Produto product = product(5);
        Usuario user = new Usuario();
        user.setId(8L);
        when(itemValidationService.buscarProdutoOuLancar(3L)).thenReturn(product);
        when(usuarioRepository.findById(8L)).thenReturn(Optional.of(user));
        when(itemRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        ItemDTO purchase = new ItemDTO(null, true, new BigDecimal("5.25"), null, true);

        itemService.adicionarEstoque(purchase, 4, 3L);

        verify(transacaoService).criarTransacaoDeEstoque(
                new BigDecimal("21.00"),
                "Compra de estoque — Shampoo",
                user,
                product);
    }

    @Test
    void doesNotCreateFinancialExpenseForStockNotMarkedAsPurchase() {
        Produto product = product(5);
        when(itemValidationService.buscarProdutoOuLancar(3L)).thenReturn(product);
        when(itemRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        ItemDTO adjustment = new ItemDTO(null, true, new BigDecimal("5.25"), null, false);

        itemService.adicionarEstoque(adjustment, 4, 3L);

        verify(transacaoService, never()).criarTransacaoDeEstoque(
                any(BigDecimal.class), any(), any(), any());
    }

    @Test
    void rejectsPurchaseEntryWithoutPositiveUnitPriceBeforeSavingStock() {
        ItemDTO invalidPurchase = new ItemDTO(null, true, BigDecimal.ZERO, null, true);

        assertThrows(IllegalArgumentException.class,
                () -> itemService.adicionarEstoque(invalidPurchase, 2, 3L));

        verify(itemRepository, never()).saveAll(anyList());
        verify(transacaoService, never()).criarTransacaoDeEstoque(
                any(BigDecimal.class), any(), any(), any());
    }

    @Test
    void publishesOnlyWhenStockCrossesIntoAtOrBelowThreshold() {
        Produto product = product(5);
        Item item = item(product);
        when(itemRepository.findById(10L)).thenReturn(Optional.of(item));
        when(itemRepository.contarItensAtivosPorProduto(3L)).thenReturn(6L, 5L);
        when(itemRepository.save(item)).thenReturn(item);

        itemService.removerEstoque(10L);

        ArgumentCaptor<NotificationMessage> message = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(outboxService).enqueue(message.capture(), eq("notification.stock.below-threshold"));
        org.junit.jupiter.api.Assertions.assertEquals("CRITICAL", message.getValue().level());
        org.junit.jupiter.api.Assertions.assertEquals("STOCK_BELOW_THRESHOLD", message.getValue().eventType());
        verify(transacaoService, never()).criarTransacaoDeEstoque(
                any(BigDecimal.class), any(), any(), any());
    }

    @Test
    void doesNotPublishAgainWhenStockWasAlreadyAtOrBelowThreshold() {
        Produto product = product(5);
        Item item = item(product);
        when(itemRepository.findById(10L)).thenReturn(Optional.of(item));
        when(itemRepository.contarItensAtivosPorProduto(3L)).thenReturn(5L, 4L);
        when(itemRepository.save(item)).thenReturn(item);

        itemService.removerEstoque(10L);

        verify(outboxService, never()).enqueue(any(NotificationMessage.class), any());
    }

    @Test
    void consumingStockInSessionDoesNotCreateFinancialReversal() {
        Produto product = product(5);
        Item item = item(product);
        when(itemRepository.findById(10L)).thenReturn(Optional.of(item));
        when(itemRepository.contarItensAtivosPorProduto(3L)).thenReturn(1L, 0L);
        when(itemValidationService.buscarAgendamentoOuLancar(15L)).thenReturn(new Agendamento());
        when(itemRepository.save(item)).thenReturn(item);

        itemService.atualizarEstoqueComAgendamento(10L, 15L);

        verify(transacaoService, never()).criarTransacaoDeEstoque(
                any(BigDecimal.class), any(), any(), any());
    }

    private static Produto product(int threshold) {
        Produto product = new Produto();
        product.setId(3L);
        product.setNome("Shampoo");
        product.setFkUsuario(8L);
        product.setQtdMinAlerta(threshold);
        return product;
    }

    private static Item item(Produto product) {
        Item item = new Item();
        item.setId(10L);
        item.setSeAtivo(true);
        item.setProduto(product);
        return item;
    }
}
