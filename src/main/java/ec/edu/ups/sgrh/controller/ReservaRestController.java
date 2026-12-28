package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.CancelacionRequest;
import ec.edu.ups.sgrh.request.ReservaActualizarRequest;
import ec.edu.ups.sgrh.request.ReservaRequest;
import ec.edu.ups.sgrh.response.CancelacionResponseRest;
import ec.edu.ups.sgrh.response.ReservaResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.ReservaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reservas")
@Tag(name = "Reservas", description = "Creación, consulta, modificación y cancelación (RF-11, RF-12, RF-14, RF-15)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class ReservaRestController {

    private final ReservaService reservaService;

    public ReservaRestController(ReservaService reservaService) {
        this.reservaService = reservaService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
    @Operation(summary = "Crear reserva",
            description = "Administrador y Recepcionista. Se crea con un código único y el precio de cada noche "
                    + "según la tarifa de esa fecha. Queda PENDIENTE, o CONFIRMADA si el anticipo opcional "
                    + "alcanza el mínimo. Si el anticipo no se puede registrar, la reserva no se crea.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Reserva creada",
                    content = @Content(schema = @Schema(implementation = ReservaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409",
                    description = "Habitación no disponible: ya reservada en esas fechas o en mantenimiento",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422",
                    description = "Fechas inválidas, sin adultos, huéspedes sobre la capacidad, cliente o "
                    + "habitación inexistente, habitación repetida, noche sin tarifa, el hotel no tiene "
                    + "parámetros configurados, o el anticipo no es válido o no tiene regla contable",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ReservaResponseRest> crear(
            @Valid @RequestBody ReservaRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(ReservaResponseRest::new,
                reservaService.crear(request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA', 'CONTADOR')")
    @Operation(summary = "Listar reservas",
            description = "Administrador, Recepcionista y Contador. Listado paginado (page y size), ordenado por "
                    + "fecha de llegada. Con desde y hasta devuelve las reservas cuya estadía toca ese rango.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de reservas",
                    content = @Content(schema = @Schema(implementation = ReservaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Filtro con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "La fecha hasta es anterior a la fecha desde",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ReservaResponseRest> listar(
            @Parameter(description = "Primer día del rango", example = "2027-07-01")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Último día del rango", example = "2027-07-31")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @Parameter(description = "Filtra por estado", schema = @Schema(allowableValues = {
                    "PENDIENTE", "CONFIRMADA", "EN_CURSO", "FINALIZADA", "CANCELADA", "NO_SHOW"}))
            @RequestParam(required = false)
            @Pattern(regexp = "PENDIENTE|CONFIRMADA|EN_CURSO|FINALIZADA|CANCELADA|NO_SHOW",
                    message = "El estado no es válido")
            String estado,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(ReservaResponseRest::new,
                reservaService.listar(desde, hasta, estado, pageable)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA', 'CONTADOR')")
    @Operation(summary = "Consultar reserva", description = "Administrador, Recepcionista y Contador.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Reserva encontrada",
                    content = @Content(schema = @Schema(implementation = ReservaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La reserva no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ReservaResponseRest> obtener(@PathVariable UUID id) {
        return ResponseEntity.ok(RespuestasRest.con(ReservaResponseRest::new, reservaService.obtener(id)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
    @Operation(summary = "Modificar reserva",
            description = "Administrador y Recepcionista. Solo PENDIENTE o CONFIRMADA. Reemplaza fechas, "
                    + "habitaciones y huéspedes, y recalcula todas las noches con las tarifas actuales. Una "
                    + "PENDIENTE que ya alcanza el anticipo se confirma; una CONFIRMADA que deja de alcanzarlo "
                    + "sigue CONFIRMADA y la respuesta lo indica en aviso.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Reserva modificada",
                    content = @Content(schema = @Schema(implementation = ReservaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La reserva no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409",
                    description = "Habitación no disponible, o la reserva ya no está PENDIENTE ni "
                    + "CONFIRMADA",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422",
                    description = "Fechas inválidas, sin adultos, huéspedes sobre la capacidad, "
                    + "habitación inexistente o repetida, noche sin tarifa, o nuevo total menor que lo pagado",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ReservaResponseRest> modificar(
            @Parameter(description = "Id de la reserva") @PathVariable UUID id,
            @Valid @RequestBody ReservaActualizarRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(ReservaResponseRest::new,
                reservaService.modificar(id, request, RespuestasRest.idUsuario(jwt))));
    }

    @PostMapping("/{id}/cancelacion")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE') "
            + "or (hasRole('RECEPCIONISTA') and #request.sinPenalidad() != true)")
    @Operation(summary = "Cancelar reserva",
            description = "Administrador, Gerente y Recepcionista. Solo PENDIENTE o CONFIRMADA. Libera las "
                    + "habitaciones. Si faltan menos horas de las permitidas para el check-in, calcula la "
                    + "penalidad sobre lo pagado, según los parámetros de la reserva. Solo el Administrador y el "
                    + "Gerente pueden enviar sinPenalidad=true. No genera devolución ni asiento contable.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Reserva cancelada",
                    content = @Content(schema = @Schema(implementation = CancelacionResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La reserva no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "La reserva ya no está PENDIENTE ni CONFIRMADA",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<CancelacionResponseRest> cancelar(
            @Parameter(description = "Id de la reserva") @PathVariable UUID id,
            @Valid @RequestBody CancelacionRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(CancelacionResponseRest::new,
                reservaService.cancelar(id, request, RespuestasRest.idUsuario(jwt))));
    }
}
