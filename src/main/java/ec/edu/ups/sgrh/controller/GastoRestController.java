package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.GastoRequest;
import ec.edu.ups.sgrh.response.GastoResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.GastoService;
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
import org.springframework.format.annotation.DateTimeFormat;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/gastos")
@Tag(name = "Gastos", description = "Gastos operativos con su asiento contable (RF-24, RF-25)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class GastoRestController {

    private final GastoService gastoService;

    public GastoRestController(GastoService gastoService) {
        this.gastoService = gastoService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE', 'CONTADOR')")
    @Operation(summary = "Registrar gasto",
            description = "Administrador, Gerente y Contador. Guarda el gasto con su asiento, o no guarda nada. El "
                    + "asiento carga la cuenta del gasto y abona la cuenta del haber de la regla contable GASTO de "
                    + "la forma de pago o, si no hay, de la que no tiene forma de pago. No se admiten dos gastos "
                    + "con el mismo proveedor y número de comprobante, sin distinguir mayúsculas ni espacios en los "
                    + "extremos. Un gasto no se edita ni se elimina.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Gasto registrado",
                    content = @Content(schema = @Schema(implementation = GastoResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Ya existe un gasto de ese proveedor con ese "
                    + "número de comprobante, o hay otra operación simultánea",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422",
                    description = "Fecha futura; valor no positivo; cuenta inexistente, inactiva, que no es de "
                    + "tipo GASTO o de movimiento; sin regla contable GASTO para la forma de pago, o con más de "
                    + "una; o su cuenta del haber no está activa, no es de movimiento o es la misma del gasto",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<GastoResponseRest> registrar(
            @Valid @RequestBody GastoRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(GastoResponseRest::new,
                gastoService.registrar(request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE', 'CONTADOR')")
    @Operation(summary = "Listar gastos",
            description = "Administrador, Gerente y Contador. Listado paginado (page y size), por fecha. desde y "
                    + "hasta son opcionales y se incluyen en el rango.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de gastos",
                    content = @Content(schema = @Schema(implementation = GastoResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Fecha con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "La fecha hasta es anterior a la fecha desde",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<GastoResponseRest> listar(
            @Parameter(description = "Primer día del rango", example = "2026-12-01")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Último día del rango", example = "2026-12-31")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(GastoResponseRest::new,
                gastoService.listar(desde, hasta, pageable)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE', 'CONTADOR')")
    @Operation(summary = "Consultar gasto", description = "Administrador, Gerente y Contador.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Gasto encontrado",
                    content = @Content(schema = @Schema(implementation = GastoResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El gasto no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<GastoResponseRest> obtener(
            @Parameter(description = "Id del gasto") @PathVariable UUID id) {
        return ResponseEntity.ok(RespuestasRest.con(GastoResponseRest::new, gastoService.obtener(id)));
    }
}
