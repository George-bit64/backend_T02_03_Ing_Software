package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.NotaCreditoRequest;
import ec.edu.ups.sgrh.response.NotaCreditoResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.NotaCreditoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/facturas/{id}/nota-credito")
@Tag(name = "Notas de crédito", description = "Anulación de facturas (RF-22). El SRI, el XML y su firma son "
        + "simulados: no tienen validez tributaria. No genera asiento, devolución ni cambios en los pagos")
@ApiResponses({
        @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class NotaCreditoRestController {

    private final NotaCreditoService notaCreditoService;

    public NotaCreditoRestController(NotaCreditoService notaCreditoService) {
        this.notaCreditoService = notaCreditoService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'CONTADOR')")
    @Operation(summary = "Anular factura con nota de crédito",
            description = "Administrador y Contador. Solo para una factura AUTORIZADA sin nota. Guarda la nota y la "
                    + "envía al SRI simulado; responde 201 con cualquier resultado. AUTORIZADA: la factura queda "
                    + "ANULADA y se puede emitir otra para la reserva. RECHAZADA (con motivoRechazo) o "
                    + "PENDIENTE_ENVIO: la factura sigue AUTORIZADA y la nota se reenvía a mano.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Nota guardada; el campo estado indica el resultado "
                    + "del envío",
                    content = @Content(schema = @Schema(implementation = NotaCreditoResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La factura no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "La factura no está AUTORIZADA o ya tiene una nota",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<NotaCreditoResponseRest> emitir(
            @Parameter(description = "Id de la factura") @PathVariable UUID id,
            @Valid @RequestBody NotaCreditoRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(NotaCreditoResponseRest::new,
                notaCreditoService.emitir(id, request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA', 'CONTADOR')")
    @Operation(summary = "Consultar nota de crédito", description = "Administrador, Recepcionista y Contador.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Nota encontrada",
                    content = @Content(schema = @Schema(implementation = NotaCreditoResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La factura no existe o no tiene nota de crédito",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<NotaCreditoResponseRest> obtener(
            @Parameter(description = "Id de la factura") @PathVariable UUID id) {
        return ResponseEntity.ok(RespuestasRest.con(NotaCreditoResponseRest::new, notaCreditoService.obtener(id)));
    }

    @PostMapping("/reenvio")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'CONTADOR')")
    @Operation(summary = "Reenviar nota de crédito",
            description = "Administrador y Contador. Solo para una nota PENDIENTE_ENVIO o RECHAZADA: envía de "
                    + "inmediato la misma nota, con su motivo y su fecha. No hay reintentos automáticos.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Nota reenviada; el campo estado indica el resultado",
                    content = @Content(schema = @Schema(implementation = NotaCreditoResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La factura no existe o no tiene nota de crédito",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "La nota ya está AUTORIZADA",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<NotaCreditoResponseRest> reenviar(
            @Parameter(description = "Id de la factura") @PathVariable UUID id,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(NotaCreditoResponseRest::new,
                notaCreditoService.reenviar(id, RespuestasRest.idUsuario(jwt))));
    }
}
