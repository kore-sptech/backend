package kore.backend.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import kore.backend.messaging.NotificationMessage;
import kore.backend.messaging.NotificationOutboxService;
import kore.backend.model.Agendamento;
import kore.backend.model.Usuario;
import kore.backend.model.enums.StatusAgendamento;
import kore.backend.repository.AgendamentoRepository;
import kore.backend.service.ServerSentEventService;
import org.springframework.context.ApplicationEventPublisher;

class AgendamentoSchedulerNotificationTest {

    private AgendamentoRepository agendamentoRepository;
    private NotificationOutboxService outboxService;
    private ApplicationEventPublisher eventPublisher;
    private AgendamentoScheduler scheduler;

    @BeforeEach
    void setUp() {
        agendamentoRepository = mock(AgendamentoRepository.class);
        outboxService = mock(NotificationOutboxService.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        scheduler = new AgendamentoScheduler(
                mock(ServerSentEventService.class),
                agendamentoRepository,
                eventPublisher,
                outboxService);
        ReflectionTestUtils.setField(scheduler, "appointmentRoutingKey", "notification.appointment.upcoming");
    }

    @Test
    void publishesUpcomingAppointmentsRegardlessOfConfirmationStatus() {
        Usuario owner = new Usuario();
        owner.setId(7L);
        LocalDateTime now = LocalDateTime.now();
        Agendamento pending = Agendamento.builder()
                .id(42L)
                .cliente("Cliente")
                .inicio(now.plusMinutes(5))
                .usuario(owner)
                .status(StatusAgendamento.PENDENTE)
                .build();
        Agendamento confirmed = Agendamento.builder()
                .id(43L)
                .cliente("Cliente")
                .inicio(now.plusMinutes(10))
                .usuario(owner)
                .status(StatusAgendamento.CONFIRMADO)
                .build();
        when(agendamentoRepository.findByInicioBetweenAndStatusNot(
                any(), any(), eq(StatusAgendamento.CANCELADO)))
                .thenReturn(List.of(pending, confirmed));

        scheduler.verificarAgendamentosProximos();

        ArgumentCaptor<NotificationMessage> event = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(outboxService, times(2)).enqueue(event.capture(), eq("notification.appointment.upcoming"));
        verify(eventPublisher, times(2)).publishEvent(any(AgendamentoProximoEvent.class));
        ArgumentCaptor<LocalDateTime> windowStart = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> windowEnd = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(agendamentoRepository).findByInicioBetweenAndStatusNot(
                windowStart.capture(), windowEnd.capture(), eq(StatusAgendamento.CANCELADO));
        assertEquals(Duration.ofHours(24), Duration.between(windowStart.getValue(), windowEnd.getValue()));
        assertTrue(pending.getInicio().isAfter(windowStart.getValue()));
        assertTrue(pending.getInicio().isBefore(windowEnd.getValue()));
        assertTrue(confirmed.getInicio().isAfter(windowStart.getValue()));
        assertTrue(confirmed.getInicio().isBefore(windowEnd.getValue()));
        assertEquals(StatusAgendamento.PENDENTE, pending.getStatus());
        assertEquals(StatusAgendamento.CONFIRMADO, confirmed.getStatus());
        assertEquals(List.of(42L, 43L), event.getAllValues().stream()
                .map(NotificationMessage::entidadeId)
                .toList());
        assertTrue(event.getAllValues().stream().allMatch(message ->
                message.eventType().equals("APPOINTMENT_UPCOMING")
                        && message.userId().equals(7L)
                        && message.entidadeTipo().equals("APPOINTMENT")
                        && message.acaoTipo().equals("VER_AGENDAMENTO")));
    }
}
