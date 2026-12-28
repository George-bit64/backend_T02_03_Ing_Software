package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.ReglaContableRequest;
import ec.edu.ups.sgrh.response.ReglaContableResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.ReglaContableService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reglas-contables")
@PreAuthorize("hasAnyRole('ADMINISTRADOR', 'CONTADOR')")
@Tag(name = "Reglas contables", description = "Cuentas del debe y del haber por operación; Administrador y "
        + "Contador (RF-03, RF-25)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no es Administrador "
                + "ni Contador",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class ReglaContableRestController {

    private final ReglaContableService reglaContableService;

    public ReglaContableRestController(ReglaContableService reglaContableService) {
        this.reglaContableService = reglaContableService;
    }

    @PostMapping
    @Operation(summary = "Crear regla contable",
            description = "Las dos cuentas deben existir, ser distintas, estar activas y ser de "
                    + "movimiento. La operación es PAGO o GASTO.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Regla creada",
                    content = @Content(schema = @Schema(implementation = ReglaContableResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "La cuenta del debe o del haber no existe, no es "
                    + "de movimiento o está inactiva; o es la misma en ambos lados",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ReglaContableResponseRest> crear(
            @Valid @RequestBody ReglaContableRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(ReglaContableResponseRest::new,
                reglaContableService.crear(request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @Operation(summary = "Listar reglas contables",
            description = "Listado paginado (page y size), ordenado por operación y forma de pago.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de reglas",
                    content = @Content(schema = @Schema(implementation = ReglaContableResponseRest.class)))
    })
    public ResponseEntity<ReglaContableResponseRest> listar(
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(ReglaContableResponseRest::new,
                reglaContableService.listar(pageable)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar regla contable")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Regla encontrada",
                    content = @Content(schema = @Schema(implementation = ReglaContableResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La regla no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ReglaContableResponseRest> obtener(
            @PathVariable UUID id) {
        return ResponseEntity.ok(RespuestasRest.con(ReglaContableResponseRest::new,
                reglaContableService.obtener(id)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Editar regla contable",
            description = "Las dos cuentas deben existir, ser distintas, estar activas y ser de "
                    + "movimiento. La operación es PAGO o GASTO.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Regla actualizada",
                    content = @Content(schema = @Schema(implementation = ReglaContableResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La regla no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "La cuenta del debe o del haber no existe, no es "
                    + "de movimiento o está inactiva; o es la misma en ambos lados",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ReglaContableResponseRest> actualizar(
            @PathVariable UUID id,
            @Valid @RequestBody ReglaContableRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(ReglaContableResponseRest::new,
                reglaContableService.actualizar(id, request, RespuestasRest.idUsuario(jwt))));
    }
}
