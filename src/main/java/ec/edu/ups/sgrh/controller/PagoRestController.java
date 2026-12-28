package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.PagoRequest;
import ec.edu.ups.sgrh.response.PagoResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.PagoService;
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
@RequestMapping("/api/v1/reservas/{id}/pagos")
@Tag(name = "Pagos", description = "Pagos de una reserva, con su ingreso y su asiento contable (RF-21, RF-23, RF-25)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class PagoRestController {

    private final PagoService pagoService;

    public PagoRestController(PagoService pagoService) {
        this.pagoService = pagoService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
    @Operation(summary = "Registrar pago",
            description = "Administrador y Recepcionista. Guarda el pago con su ingreso y su asiento, o no guarda "
                    + "nada, y devuelve el saldo actualizado. La reserva pasa de PENDIENTE a CONFIRMADA cuando sus "
                    + "pagos alcanzan el anticipo mínimo. Una PENDIENTE o CONFIRMADA no admite pagos después de "
                    + "la hora de check-out del día siguiente a la llegada; si sigue PENDIENTE, se pueden cambiar "
                    + "sus fechas antes de cobrar. Un pago no se edita ni se elimina.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Pago registrado",
                    content = @Content(schema = @Schema(implementation = PagoResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La reserva no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409",
                    description = "La reserva está cancelada, finalizada o en No-show; venció su plazo de "
                    + "check-in; o hay otra operación simultánea",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422",
                    description = "Valor no positivo o mayor que el saldo; sin regla contable PAGO para "
                    + "la forma de pago, o con más de una; o una de sus cuentas no está activa o no es de "
                    + "movimiento",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<PagoResponseRest> registrar(
            @Parameter(description = "Id de la reserva") @PathVariable UUID id,
            @Valid @RequestBody PagoRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(PagoResponseRest::new,
                pagoService.registrar(id, request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA', 'CONTADOR')")
    @Operation(summary = "Listar pagos de una reserva",
            description = "Administrador, Recepcionista y Contador. Listado paginado (page y size), del más antiguo "
                    + "al más reciente. El saldo es el actual de la reserva, igual en todos los elementos.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de pagos",
                    content = @Content(schema = @Schema(implementation = PagoResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La reserva no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<PagoResponseRest> listar(
            @Parameter(description = "Id de la reserva") @PathVariable UUID id,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(PagoResponseRest::new, pagoService.listar(id, pageable)));
    }
}
