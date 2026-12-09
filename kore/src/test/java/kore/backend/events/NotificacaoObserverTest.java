package kore.backend.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import kore.backend.model.Agendamento;
import kore.backend.model.Usuario;
import kore.backend.model.enums.StatusAgendamento;
import kore.backend.repository.AgendamentoRepository;
import kore.backend.repository.NotificacaoRepository;
import kore.backend.service.ServerSentEventService;

class NotificacaoObserverTest {

    @Test
    void sendsUpcomingNotificationWithoutChangingAppointmentStatus() {
        NotificacaoRepository notificacaoRepository = mock(NotificacaoRepository.class);
        AgendamentoRepository agendamentoRepository = mock(AgendamentoRepository.class);
        ServerSentEventService sseService = mock(ServerSentEventService.class);
        NotificacaoObserver observer = new NotificacaoObserver(
                notificacaoRepository,
                sseService,
                agendamentoRepository);

        Usuario owner = new Usuario();
        owner.setId(7L);
        Agendamento appointment = Agendamento.builder()
                .id(42L)
                .cliente("Cliente")
                .inicio(LocalDateTime.now().plusHours(1))
                .fim(LocalDateTime.now().plusHours(1).plusMinutes(30))
                .referencias(List.of())
                .usuario(owner)
                .status(StatusAgendamento.CONFIRMADO)
                .build();
        when(agendamentoRepository.findByIdWithReferencias(42L)).thenReturn(Optional.of(appointment));
        when(notificacaoRepository.existsByAgendamento(appointment)).thenReturn(false);

        observer.onAgendamentoProximo(new AgendamentoProximoEvent(this, 42L));

        assertEquals(StatusAgendamento.CONFIRMADO, appointment.getStatus());
        verify(notificacaoRepository).save(any());
        verify(sseService).sendNotification(any(), org.mockito.ArgumentMatchers.eq(appointment));
        verify(agendamentoRepository, never()).save(any(Agendamento.class));
    }
}
