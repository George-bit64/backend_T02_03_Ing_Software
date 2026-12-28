package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.TarifaRequest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.response.TarifaResponseRest;
import ec.edu.ups.sgrh.service.TarifaService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tarifas")
@Tag(name = "Tarifas", description = "Precio por noche según tipo de habitación y temporada (RF-09)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class TarifaRestController {

    private final TarifaService tarifaService;

    public TarifaRestController(TarifaService tarifaService) {
        this.tarifaService = tarifaService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMINISTRADOR')")
    @Operation(summary = "Crear tarifa",
            description = "Solo Administrador. El precio no incluye IVA y las dos fechas cuentan como vigentes.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Tarifa creada",
                    content = @Content(schema = @Schema(implementation = TarifaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Ya existe una tarifa del mismo tipo que comparte "
                    + "al menos un día",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "El tipo de habitación no existe, o la fecha de "
                    + "fin es anterior a la de inicio",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<TarifaResponseRest> crear(
            @Valid @RequestBody TarifaRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(TarifaResponseRest::new,
                tarifaService.crear(request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
    @Operation(summary = "Listar tarifas",
            description = "Administrador y Recepcionista. Listado paginado (page y size), ordenado por tipo y "
                    + "fecha de inicio.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de tarifas",
                    content = @Content(schema = @Schema(implementation = TarifaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Filtro con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<TarifaResponseRest> listar(
            @Parameter(description = "Filtra por tipo de habitación") @RequestParam(required = false) UUID tipoId,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(TarifaResponseRest::new,
                tarifaService.listar(tipoId, pageable)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
    @Operation(summary = "Consultar tarifa",
            description = "Administrador y Recepcionista.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tarifa encontrada",
                    content = @Content(schema = @Schema(implementation = TarifaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La tarifa no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<TarifaResponseRest> obtener(
            @PathVariable UUID id) {
        return ResponseEntity.ok(RespuestasRest.con(TarifaResponseRest::new,
                tarifaService.obtener(id)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMINISTRADOR')")
    @Operation(summary = "Editar tarifa",
            description = "Solo Administrador. El precio no incluye IVA y las dos fechas cuentan como vigentes.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tarifa actualizada",
                    content = @Content(schema = @Schema(implementation = TarifaResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La tarifa no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Ya existe una tarifa del mismo tipo que comparte "
                    + "al menos un día",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "El tipo de habitación no existe, o la fecha de "
                    + "fin es anterior a la de inicio",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<TarifaResponseRest> actualizar(
            @PathVariable UUID id,
            @Valid @RequestBody TarifaRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(TarifaResponseRest::new,
                tarifaService.actualizar(id, request, RespuestasRest.idUsuario(jwt))));
    }
}
