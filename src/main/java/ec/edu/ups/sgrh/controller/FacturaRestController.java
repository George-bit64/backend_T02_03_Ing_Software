package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.FacturaRequest;
import ec.edu.ups.sgrh.response.FacturaResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.FacturaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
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
@RequestMapping("/api/v1")
@Tag(name = "Facturas", description = "Facturas de las reservas (RF-19, RF-20). El SRI, el XML y su firma son "
        + "simulados: las facturas no tienen validez tributaria")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class FacturaRestController {

    private final FacturaService facturaService;

    public FacturaRestController(FacturaService facturaService) {
        this.facturaService = facturaService;
    }

    @PostMapping("/reservas/{id}/facturas")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
    @Operation(summary = "Emitir factura",
            description = "Administrador y Recepcionista. Solo para una reserva FINALIZADA sin factura vigente. El "
                    + "cuerpo es opcional: sin datos, se factura al cliente de la reserva. Guarda la factura y la "
                    + "envía al SRI simulado; responde 201 con cualquier resultado: AUTORIZADA, RECHAZADA (con "
                    + "motivoRechazo) o PENDIENTE_ENVIO, que se reintenta cada 10 minutos durante 24 horas.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Factura guardada; el campo estado indica el resultado "
                    + "del envío",
                    content = @Content(schema = @Schema(implementation = FacturaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La reserva no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409",
                    description = "La reserva no está FINALIZADA o ya tiene una factura vigente",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422",
                    description = "El total supera el máximo para consumidor final, el cliente no existe, o se "
                    + "indicó a la vez un cliente y consumidor final",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<FacturaResponseRest> emitir(
            @Parameter(description = "Id de la reserva") @PathVariable UUID id,
            @Valid @RequestBody(required = false) FacturaRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(FacturaResponseRest::new,
                facturaService.emitir(id, request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping("/reservas/{id}/facturas")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA', 'CONTADOR')")
    @Operation(summary = "Listar facturas de una reserva",
            description = "Administrador, Recepcionista y Contador. Listado paginado (page y size), por número. "
                    + "Incluye las rechazadas y las anuladas.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de facturas",
                    content = @Content(schema = @Schema(implementation = FacturaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La reserva no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<FacturaResponseRest> listar(
            @Parameter(description = "Id de la reserva") @PathVariable UUID id,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(FacturaResponseRest::new, facturaService.listar(id, pageable)));
    }

    @GetMapping("/facturas/{id}")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA', 'CONTADOR')")
    @Operation(summary = "Consultar factura", description = "Administrador, Recepcionista y Contador.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Factura encontrada",
                    content = @Content(schema = @Schema(implementation = FacturaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La factura no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<FacturaResponseRest> obtener(
            @Parameter(description = "Id de la factura") @PathVariable UUID id) {
        return ResponseEntity.ok(RespuestasRest.con(FacturaResponseRest::new, facturaService.obtener(id)));
    }

    @PostMapping("/facturas/{id}/reenvio")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA', 'CONTADOR')")
    @Operation(summary = "Reenviar factura",
            description = "Administrador, Recepcionista y Contador. Solo para una factura en ERROR_ENVIO, después de "
                    + "24 horas sin respuesta. Pone el contador de intentos en 0, la envía de inmediato al SRI "
                    + "simulado y, si no responde, vuelve a reintentar durante 24 horas.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Factura reenviada; el campo estado indica el resultado",
                    content = @Content(schema = @Schema(implementation = FacturaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La factura no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "La factura no está en ERROR_ENVIO",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<FacturaResponseRest> reenviar(
            @Parameter(description = "Id de la factura") @PathVariable UUID id,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(FacturaResponseRest::new,
                facturaService.reenviar(id, RespuestasRest.idUsuario(jwt))));
    }
}
