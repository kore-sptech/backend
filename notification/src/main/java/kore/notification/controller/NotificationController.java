package kore.notification.controller;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import kore.notification.application.useCases.ManageNotificationsUseCase;
import kore.notification.entities.Notification;
import kore.notification.entities.valueObject.NotificationLevel;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/notificacoes")
@RequiredArgsConstructor
@Tag(name = "Notificações", description = "Consulta e atualização das notificações do usuário autenticado")
@SecurityRequirement(name = "bearerAuth")
public class NotificationController {

    private final ManageNotificationsUseCase manageNotificationsUseCase;

    @GetMapping
    @Operation(summary = "Listar notificações do usuário autenticado")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Notificações listadas"),
            @ApiResponse(responseCode = "401", description = "Não autorizado")
    })
    public ResponseEntity<List<NotificationResponse>> list(@AuthenticationPrincipal Long userId) {
        return ResponseEntity.ok(manageNotificationsUseCase.listForUser(userId).stream()
                .map(NotificationResponse::from)
                .toList());
    }

    @PatchMapping("/{id}/lida")
    @Operation(summary = "Marcar uma notificação como lida")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Notificação atualizada"),
            @ApiResponse(responseCode = "404", description = "Notificação não encontrada")
    })
    public ResponseEntity<NotificationResponse> markAsRead(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId) {
        return manageNotificationsUseCase.markAsRead(id, userId)
                .map(NotificationResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/{id}/ignorar")
    @Operation(summary = "Ignorar uma notificação")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Notificação ignorada"),
            @ApiResponse(responseCode = "404", description = "Notificação não encontrada")
    })
    public ResponseEntity<Void> ignore(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId) {
        return manageNotificationsUseCase.ignore(id, userId).isPresent()
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    public record NotificationResponse(
            Long id,
            String titulo,
            String mensagem,
            String tipo,
            String severidade,
            String entidadeTipo,
            Long entidadeId,
            String acaoTipo,
            String eventType,
            boolean lida,
            LocalDateTime criadaEm) {

        private static NotificationResponse from(Notification notification) {
            return new NotificationResponse(
                    notification.getId(),
                    notification.getTitle(),
                    notification.getMessage(),
                    notification.getType().name(),
                    mapSeverity(notification.getLevel()),
                    notification.getEntityType(),
                    notification.getEntityId(),
                    notification.getActionType(),
                    notification.getEventType(),
                    notification.isRead(),
                    notification.getCreatedAt());
        }

        private static String mapSeverity(NotificationLevel level) {
            return switch (level) {
                case INFO -> "INFORMATIVO";
                case WARNING -> "ATENCAO";
                case CRITICAL -> "CRITICO";
            };
        }
    }
}
