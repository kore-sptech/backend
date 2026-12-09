package kore.backend.service;

import kore.backend.messaging.NotificationOutboxService;
import kore.backend.messaging.NotificationMessage;
import kore.backend.model.Agendamento;
import kore.backend.model.Transacao;
import kore.backend.model.Usuario;
import kore.backend.model.enums.CategoriaTransacao;
import kore.backend.model.enums.StatusAgendamento;
import kore.backend.model.enums.TipoTransacao;
import kore.backend.repository.AgendamentoRepository;
import kore.backend.repository.FotoRepository;
import kore.backend.repository.ItemRepository;
import kore.backend.repository.TransacaoRepository;
import kore.backend.service.cache.MetricasCacheService;
import kore.backend.service.policy.AgendamentoPolicy;
import kore.backend.service.validation.AgendamentoValidationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgendamentoFinanceIntegrationTest {

    @Mock
    private AgendamentoRepository agendamentoRepository;
    @Mock
    private FotoRepository fotoRepository;
    @Mock
    private ItemRepository itemRepository;
    @Mock
    private TransacaoRepository transacaoRepository;
    @Mock
    private AgendamentoValidationService agendamentoValidationService;
    @Mock
    private AgendamentoPolicy agendamentoPolicy;
    @Mock
    private NotificationOutboxService notificationOutboxService;
    @Mock
    private S3StorageService s3StorageService;
    @Mock
    private MetricasCacheService metricasCacheService;

    private AgendamentoService service;

    @BeforeEach
    void setUp() {
        service = new AgendamentoService(
                agendamentoRepository,
                fotoRepository,
                itemRepository,
                transacaoRepository,
                agendamentoValidationService,
                agendamentoPolicy,
                notificationOutboxService,
                s3StorageService,
                metricasCacheService);
    }

    @Test
    void confirmarPagamentoRegistraEntradaVinculadaASessaoEInvalidaMetricas() {
        Usuario usuario = usuario(7L);
        Agendamento agendamento = agendamento(usuario, new BigDecimal("250.50"));
        when(agendamentoRepository.findById(agendamento.getId()))
                .thenReturn(Optional.of(agendamento));
        when(transacaoRepository.save(any(Transacao.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.confirmarPagamento(agendamento.getId(), usuario);

        ArgumentCaptor<Transacao> transacaoCaptor = ArgumentCaptor.forClass(Transacao.class);
        verify(transacaoRepository).save(transacaoCaptor.capture());
        Transacao transacao = transacaoCaptor.getValue();

        assertEquals(new BigDecimal("250.50"), transacao.getValor());
        assertEquals("Sessão: Cliente Teste", transacao.getNome());
        assertEquals(TipoTransacao.ENTRADA, transacao.getTipo());
        assertEquals(CategoriaTransacao.SESSAO, transacao.getCategoria());
        assertSame(usuario, transacao.getUsuario());
        assertSame(agendamento, transacao.getSessao());
        assertSame(transacao, agendamento.getTransacao());
        assertEquals(StatusAgendamento.CONFIRMADO_PAGAMENTO, agendamento.getStatus());
        verify(agendamentoRepository).save(agendamento);
        verify(metricasCacheService).invalidarPorUsuario(7L);
    }

    @Test
    void confirmarPagamentoAtualizaTransacaoExistenteSemCriarDuplicata() {
        Usuario usuario = usuario(7L);
        Agendamento agendamento = agendamento(usuario, new BigDecimal("250.50"));
        Transacao transacao = new Transacao();
        agendamento.setTransacao(transacao);
        transacao.setSessao(agendamento);
        when(agendamentoRepository.findById(agendamento.getId()))
                .thenReturn(Optional.of(agendamento));

        service.confirmarPagamento(agendamento.getId(), usuario);

        verify(transacaoRepository).save(transacao);
        assertEquals(TipoTransacao.ENTRADA, transacao.getTipo());
        assertEquals(CategoriaTransacao.SESSAO, transacao.getCategoria());
        assertEquals(new BigDecimal("250.50"), transacao.getValor());
    }

    @Test
    void confirmarPagamentoComValorInvalidoNaoPersisteStatusNemTransacao() {
        Usuario usuario = usuario(7L);
        Agendamento agendamento = agendamento(usuario, BigDecimal.ZERO);
        when(agendamentoRepository.findById(agendamento.getId()))
                .thenReturn(Optional.of(agendamento));

        assertThrows(
                IllegalArgumentException.class,
                () -> service.confirmarPagamento(agendamento.getId(), usuario));

        verify(transacaoRepository, never()).save(any(Transacao.class));
        verify(agendamentoRepository, never()).save(any(Agendamento.class));
        assertEquals(StatusAgendamento.PENDENTE, agendamento.getStatus());
    }

    @Test
    void confirmarSessaoNaoRegistraReceitaAntesDoPagamento() {
        Usuario usuario = usuario(7L);
        Agendamento agendamento = agendamento(usuario, new BigDecimal("250.50"));
        when(agendamentoRepository.findById(agendamento.getId()))
                .thenReturn(Optional.of(agendamento));

        service.confirmar(agendamento.getId(), usuario);

        verify(transacaoRepository, never()).save(any(Transacao.class));
        assertEquals(StatusAgendamento.CONFIRMADO, agendamento.getStatus());
    }

    @Test
    void validarPagamentoImpedeConfirmacaoPorOutroUsuario() {
        Usuario dono = usuario(7L);
        Agendamento agendamento = agendamento(dono, new BigDecimal("250.50"));
        AgendamentoPolicy policy = new AgendamentoPolicy(agendamentoRepository);

        assertThrows(
                IllegalArgumentException.class,
                () -> policy.validarPagamento(
                        agendamento,
                        usuario(8L)));
    }

    @Test
    void cancelarAgendamentoEnfileiraNotificacaoParaSeuUsuario() {
        Usuario usuario = usuario(7L);
        Agendamento agendamento = agendamento(usuario, new BigDecimal("250.50"));
        when(agendamentoRepository.findById(agendamento.getId()))
                .thenReturn(Optional.of(agendamento));
        when(agendamentoRepository.save(agendamento)).thenReturn(agendamento);
        org.springframework.test.util.ReflectionTestUtils.setField(
                service, "appointmentRoutingKey", "notification.appointment.upcoming");

        service.cancelar(agendamento.getId(), usuario);

        ArgumentCaptor<NotificationMessage> event = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(notificationOutboxService).enqueue(event.capture(), org.mockito.ArgumentMatchers.eq(
                "notification.appointment.upcoming"));
        assertEquals("APPOINTMENT_CANCELLED", event.getValue().eventType());
        assertEquals(7L, event.getValue().userId());
        assertEquals(agendamento.getId(), event.getValue().entidadeId());
    }

    private static Agendamento agendamento(Usuario usuario, BigDecimal preco) {
        return Agendamento.builder()
                .id(42L)
                .cliente("Cliente Teste")
                .preco(preco)
                .status(StatusAgendamento.PENDENTE)
                .usuario(usuario)
                .build();
    }

    private static Usuario usuario(Long id) {
        Usuario usuario = new Usuario();
        usuario.setId(id);
        return usuario;
    }
}
