package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.CuentaContableActivacionRequest;
import ec.edu.ups.sgrh.request.CuentaContableActualizarRequest;
import ec.edu.ups.sgrh.request.CuentaContableCrearRequest;
import ec.edu.ups.sgrh.response.CuentaContableResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.CuentaContableService;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cuentas-contables")
@PreAuthorize("hasAnyRole('ADMINISTRADOR', 'CONTADOR')")
@Tag(name = "Cuentas contables", description = "Plan de cuentas; Administrador y Contador (RF-03)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no es Administrador "
                + "ni Contador",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class CuentaContableRestController {

    private final CuentaContableService cuentaContableService;

    public CuentaContableRestController(CuentaContableService cuentaContableService) {
        this.cuentaContableService = cuentaContableService;
    }

    @PostMapping
    @Operation(summary = "Crear cuenta contable",
            description = "El código es único y no se puede cambiar después. La cuenta se crea activa. "
                    + "Con padre, el código debe empezar por el del padre y un punto (1.1 -> 1.1.01).")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Cuenta creada",
                    content = @Content(schema = @Schema(implementation = CuentaContableResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Ya existe una cuenta con ese código",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "La cuenta padre no existe o es de movimiento, o el "
                    + "código no empieza por el del padre y un punto",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<CuentaContableResponseRest> crear(
            @Valid @RequestBody CuentaContableCrearRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(CuentaContableResponseRest::new,
                cuentaContableService.crear(request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @Operation(summary = "Listar el plan de cuentas",
            description = "Listado paginado (page y size), ordenado por código. Con soloRaices=true devuelve "
                    + "solo las cuentas sin padre.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de cuentas",
                    content = @Content(schema = @Schema(implementation = CuentaContableResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Parámetro con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<CuentaContableResponseRest> listar(
            @Parameter(description = "Solo cuentas de primer nivel")
            @RequestParam(defaultValue = "false") boolean soloRaices,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(CuentaContableResponseRest::new,
                cuentaContableService.listar(soloRaices, pageable)));
    }

    @GetMapping("/{codigo}")
    @Operation(summary = "Consultar cuenta contable")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cuenta encontrada",
                    content = @Content(schema = @Schema(implementation = CuentaContableResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La cuenta no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<CuentaContableResponseRest> obtener(
            @Parameter(example = "1.1.01") @PathVariable String codigo) {
        return ResponseEntity.ok(RespuestasRest.con(CuentaContableResponseRest::new,
                cuentaContableService.obtener(codigo)));
    }

    @GetMapping("/{codigo}/subcuentas")
    @Operation(summary = "Listar subcuentas",
            description = "Subcuentas directas de la cuenta, paginadas (page y size) y ordenadas por código.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de subcuentas",
                    content = @Content(schema = @Schema(implementation = CuentaContableResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La cuenta no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<CuentaContableResponseRest> listarSubcuentas(
            @Parameter(example = "1.1.01") @PathVariable String codigo,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(CuentaContableResponseRest::new,
                cuentaContableService.listarSubcuentas(codigo, pageable)));
    }

    @PutMapping("/{codigo}")
    @Operation(summary = "Editar cuenta contable",
            description = "El código no se puede cambiar. Una cuenta de movimiento no puede tener subcuentas.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cuenta actualizada",
                    content = @Content(schema = @Schema(implementation = CuentaContableResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La cuenta no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "La cuenta tiene movimientos o reglas contables y "
                    + "debe seguir siendo de movimiento, tiene movimientos y no puede cambiar de tipo, "
                    + "o tiene subcuentas y no puede ser de movimiento",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "La cuenta padre no existe, es de movimiento, es "
                    + "la misma cuenta o una de sus subcuentas; o el código no empieza por el del padre y un punto",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<CuentaContableResponseRest> actualizar(
            @Parameter(example = "1.1.01") @PathVariable String codigo,
            @Valid @RequestBody CuentaContableActualizarRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(CuentaContableResponseRest::new,
                cuentaContableService.actualizar(codigo, request, RespuestasRest.idUsuario(jwt))));
    }

    @PatchMapping("/{codigo}/activacion")
    @Operation(summary = "Activar o desactivar cuenta contable",
            description = "Una cuenta inactiva no se puede usar en reglas contables.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Estado actualizado",
                    content = @Content(schema = @Schema(implementation = CuentaContableResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La cuenta no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "No se puede desactivar: la cuenta se usa en "
                    + "reglas contables",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<CuentaContableResponseRest> cambiarActivo(
            @Parameter(example = "1.1.01") @PathVariable String codigo,
            @Valid @RequestBody CuentaContableActivacionRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(CuentaContableResponseRest::new,
                cuentaContableService.cambiarActivo(codigo, request.activo(), RespuestasRest.idUsuario(jwt))));
    }

    @DeleteMapping("/{codigo}")
    @Operation(summary = "Eliminar cuenta contable",
            description = "Solo si no tiene subcuentas, reglas contables ni movimientos. Responde con data vacía.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cuenta eliminada",
                    content = @Content(schema = @Schema(implementation = CuentaContableResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La cuenta no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "La cuenta tiene subcuentas, reglas contables o "
                    + "movimientos",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<CuentaContableResponseRest> eliminar(
            @Parameter(example = "1.1.01") @PathVariable String codigo,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        cuentaContableService.eliminar(codigo, RespuestasRest.idUsuario(jwt));
        return ResponseEntity.ok(new CuentaContableResponseRest());
    }
}
