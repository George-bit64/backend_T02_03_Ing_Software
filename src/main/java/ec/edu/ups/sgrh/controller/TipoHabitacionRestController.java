package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.TipoHabitacionRequest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.response.TipoHabitacionResponseRest;
import ec.edu.ups.sgrh.service.TipoHabitacionService;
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
@RequestMapping("/api/v1/tipos-habitacion")
@Tag(name = "Tipos de habitación", description = "Nombre, capacidad y descripción (RF-09)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class TipoHabitacionRestController {

    private final TipoHabitacionService tipoHabitacionService;

    public TipoHabitacionRestController(TipoHabitacionService tipoHabitacionService) {
        this.tipoHabitacionService = tipoHabitacionService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMINISTRADOR')")
    @Operation(summary = "Crear tipo de habitación",
            description = "Solo Administrador. El nombre es único sin distinguir mayúsculas.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Tipo de habitación creado",
                    content = @Content(schema = @Schema(implementation = TipoHabitacionResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Ya existe un tipo de habitación con ese nombre",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<TipoHabitacionResponseRest> crear(
            @Valid @RequestBody TipoHabitacionRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(TipoHabitacionResponseRest::new,
                tipoHabitacionService.crear(request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
    @Operation(summary = "Listar tipos de habitación",
            description = "Administrador y Recepcionista. Listado paginado (page y size), ordenado por nombre.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de tipos de habitación",
                    content = @Content(schema = @Schema(implementation = TipoHabitacionResponseRest.class)))
    })
    public ResponseEntity<TipoHabitacionResponseRest> listar(
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(TipoHabitacionResponseRest::new,
                tipoHabitacionService.listar(pageable)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
    @Operation(summary = "Consultar tipo de habitación",
            description = "Administrador y Recepcionista.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tipo de habitación encontrado",
                    content = @Content(schema = @Schema(implementation = TipoHabitacionResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El tipo de habitación no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<TipoHabitacionResponseRest> obtener(
            @PathVariable UUID id) {
        return ResponseEntity.ok(RespuestasRest.con(TipoHabitacionResponseRest::new,
                tipoHabitacionService.obtener(id)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMINISTRADOR')")
    @Operation(summary = "Editar tipo de habitación",
            description = "Solo Administrador. El nombre es único sin distinguir mayúsculas.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tipo de habitación actualizado",
                    content = @Content(schema = @Schema(implementation = TipoHabitacionResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El tipo de habitación no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Ya existe un tipo de habitación con ese nombre",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<TipoHabitacionResponseRest> actualizar(
            @PathVariable UUID id,
            @Valid @RequestBody TipoHabitacionRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(TipoHabitacionResponseRest::new,
                tipoHabitacionService.actualizar(id, request, RespuestasRest.idUsuario(jwt))));
    }
}
