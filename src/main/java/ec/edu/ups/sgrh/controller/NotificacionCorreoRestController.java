package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.response.NotificacionCorreoResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.NotificacionCorreoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
@Tag(name = "Notificaciones", description = "Correos de confirmación de las reservas (RF-13)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class NotificacionCorreoRestController {

    private final NotificacionCorreoService notificacionService;

    public NotificacionCorreoRestController(NotificacionCorreoService notificacionService) {
        this.notificacionService = notificacionService;
    }

    @GetMapping("/reservas/{id}/notificaciones")
    @Operation(summary = "Listar correos de una reserva",
            description = "Administrador y Recepcionista. Listado paginado (page y size). Vacío si la reserva nunca "
                    + "se ha confirmado.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de notificaciones",
                    content = @Content(schema = @Schema(implementation = NotificacionCorreoResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La reserva no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<NotificacionCorreoResponseRest> listar(
            @Parameter(description = "Id de la reserva") @PathVariable UUID id,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(NotificacionCorreoResponseRest::new,
                notificacionService.listar(id, pageable)));
    }

    @PostMapping("/notificaciones/{id}/reenvio")
    @Operation(summary = "Reenviar correo",
            description = "Administrador y Recepcionista. Solo para una notificación en ERROR, después de 60 intentos "
                    + "fallidos. La deja PENDIENTE con 0 intentos; se envía en el siguiente minuto.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Notificación PENDIENTE de envío",
                    content = @Content(schema = @Schema(implementation = NotificacionCorreoResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La notificación no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "La notificación no está en ERROR",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<NotificacionCorreoResponseRest> reenviar(
            @Parameter(description = "Id de la notificación") @PathVariable UUID id,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(NotificacionCorreoResponseRest::new,
                notificacionService.reenviar(id, RespuestasRest.idUsuario(jwt))));
    }
}
