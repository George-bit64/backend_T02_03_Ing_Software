package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.HabitacionMantenimientoRequest;
import ec.edu.ups.sgrh.request.HabitacionRequest;
import ec.edu.ups.sgrh.response.HabitacionResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.HabitacionService;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/habitaciones")
@Tag(name = "Habitaciones", description = "Habitaciones del hotel, su mantenimiento y su limpieza (RF-09, RF-18)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class HabitacionRestController {

    private final HabitacionService habitacionService;

    public HabitacionRestController(HabitacionService habitacionService) {
        this.habitacionService = habitacionService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMINISTRADOR')")
    @Operation(summary = "Crear habitación",
            description = "Solo Administrador. La habitación se crea en estado DISPONIBLE.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Habitación creada",
                    content = @Content(schema = @Schema(implementation = HabitacionResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Ya existe una habitación con ese número",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "El tipo de habitación no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<HabitacionResponseRest> crear(
            @Valid @RequestBody HabitacionRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(HabitacionResponseRest::new,
                habitacionService.crear(request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA', 'AMA_DE_LLAVES')")
    @Operation(summary = "Listar habitaciones",
            description = "Administrador, Recepcionista y Ama de llaves. Listado paginado (page y size), "
                    + "ordenado por piso y número.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de habitaciones",
                    content = @Content(schema = @Schema(implementation = HabitacionResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Filtro con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<HabitacionResponseRest> listar(
            @Parameter(description = "Filtra por tipo de habitación") @RequestParam(required = false) UUID tipoId,
            @Parameter(description = "Filtra por estado", schema = @Schema(
                    allowableValues = {"DISPONIBLE", "OCUPADA", "EN_LIMPIEZA", "MANTENIMIENTO"}))
            @RequestParam(required = false)
            @Pattern(regexp = "DISPONIBLE|OCUPADA|EN_LIMPIEZA|MANTENIMIENTO",
                    message = "El estado debe ser DISPONIBLE, OCUPADA, EN_LIMPIEZA o MANTENIMIENTO")
            String estado,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(HabitacionResponseRest::new,
                habitacionService.listar(tipoId, estado, pageable)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA', 'AMA_DE_LLAVES')")
    @Operation(summary = "Consultar habitación",
            description = "Administrador, Recepcionista y Ama de llaves.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Habitación encontrada",
                    content = @Content(schema = @Schema(implementation = HabitacionResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La habitación no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<HabitacionResponseRest> obtener(
            @PathVariable UUID id) {
        return ResponseEntity.ok(RespuestasRest.con(HabitacionResponseRest::new,
                habitacionService.obtener(id)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMINISTRADOR')")
    @Operation(summary = "Editar habitación",
            description = "Solo Administrador. No cambia el estado de la habitación.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Habitación actualizada",
                    content = @Content(schema = @Schema(implementation = HabitacionResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La habitación no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Ya existe una habitación con ese número",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "El tipo de habitación no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<HabitacionResponseRest> actualizar(
            @PathVariable UUID id,
            @Valid @RequestBody HabitacionRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(HabitacionResponseRest::new,
                habitacionService.actualizar(id, request, RespuestasRest.idUsuario(jwt))));
    }

    @PatchMapping("/{id}/mantenimiento")
    @PreAuthorize("hasRole('ADMINISTRADOR')")
    @Operation(summary = "Iniciar o terminar mantenimiento",
            description = "Solo Administrador. Con true pasa de DISPONIBLE a MANTENIMIENTO; con false, al revés.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Estado actualizado",
                    content = @Content(schema = @Schema(implementation = HabitacionResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La habitación no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "El estado actual no permite el cambio",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<HabitacionResponseRest> cambiarMantenimiento(
            @PathVariable UUID id,
            @Valid @RequestBody HabitacionMantenimientoRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(HabitacionResponseRest::new,
                habitacionService.cambiarMantenimiento(id, request.mantenimiento(), RespuestasRest.idUsuario(jwt))));
    }

    @PatchMapping("/{id}/limpieza")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'AMA_DE_LLAVES')")
    @Operation(summary = "Terminar limpieza",
            description = "Administrador y Ama de llaves. Pasa de EN_LIMPIEZA a DISPONIBLE; no lleva cuerpo.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Habitación disponible",
                    content = @Content(schema = @Schema(implementation = HabitacionResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La habitación no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "La habitación no está EN_LIMPIEZA",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<HabitacionResponseRest> terminarLimpieza(
            @PathVariable UUID id,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(HabitacionResponseRest::new,
                habitacionService.terminarLimpieza(id, RespuestasRest.idUsuario(jwt))));
    }
}
