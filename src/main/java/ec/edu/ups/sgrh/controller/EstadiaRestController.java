package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.CheckInRequest;
import ec.edu.ups.sgrh.request.CheckOutRequest;
import ec.edu.ups.sgrh.response.ReservaResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.EstadiaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reservas/{id}")
@Tag(name = "Check-in y check-out", description = "Entrada y salida de los huéspedes (RF-17, RF-18)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class EstadiaRestController {

    private final EstadiaService estadiaService;

    public EstadiaRestController(EstadiaService estadiaService) {
        this.estadiaService = estadiaService;
    }

    @PostMapping("/check-in")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
    @Operation(summary = "Registrar check-in",
            description = "Administrador y Recepcionista. Solo para una reserva CONFIRMADA, desde las 00:00 "
                    + "de su fecha de llegada hasta la hora de check-out del día siguiente, inclusive, según los "
                    + "parámetros de la reserva. No cambia sus fechas, noches ni total. Registra los huéspedes por habitación, con exactamente un titular; si un huésped ya "
                    + "existe, actualiza sus datos. Todas las habitaciones pasan de DISPONIBLE a OCUPADA.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Check-in registrado",
                    content = @Content(schema = @Schema(implementation = ReservaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La reserva no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409",
                    description = "La reserva no está CONFIRMADA, todavía no empieza o ya terminó el plazo "
                    + "para el check-in, o una "
                    + "habitación no está DISPONIBLE",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422",
                    description = "Habitación ajena a la reserva o repetida, huéspedes sobre la capacidad, "
                    + "identificación inválida, huésped repetido, o ninguno o más de un titular",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ReservaResponseRest> registrarCheckIn(
            @Parameter(description = "Id de la reserva") @PathVariable UUID id,
            @Valid @RequestBody CheckInRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(ReservaResponseRest::new,
                estadiaService.registrarCheckIn(id, request, RespuestasRest.idUsuario(jwt))));
    }

    @PostMapping("/check-out")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE') "
            + "or (hasRole('RECEPCIONISTA') and #request?.autorizarSaldo() != true)")
    @Operation(summary = "Registrar check-out",
            description = "Administrador, Gerente y Recepcionista. Solo para una reserva EN_CURSO; el cuerpo es "
                    + "opcional. Devuelve el saldo. Con saldo pendiente responde 409, salvo que el Administrador o "
                    + "el Gerente envíen autorizarSaldo=true: ese saldo ya no se podrá cobrar después. Las "
                    + "habitaciones pasan a EN_LIMPIEZA.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Check-out registrado",
                    content = @Content(schema = @Schema(implementation = ReservaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La reserva no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409",
                    description = "La reserva no está EN_CURSO o tiene un saldo pendiente sin autorizar",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ReservaResponseRest> registrarCheckOut(
            @Parameter(description = "Id de la reserva") @PathVariable UUID id,
            @Valid @RequestBody(required = false) CheckOutRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        boolean autorizarSaldo = request != null && Boolean.TRUE.equals(request.autorizarSaldo());
        return ResponseEntity.ok(RespuestasRest.con(ReservaResponseRest::new,
                estadiaService.registrarCheckOut(id, autorizarSaldo, RespuestasRest.idUsuario(jwt))));
    }
}
