package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.ParametroHotelRequest;
import ec.edu.ups.sgrh.response.ParametroHotelResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.ParametroHotelService;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/parametros")
@PreAuthorize("hasRole('ADMINISTRADOR')")
@Tag(name = "Parámetros del hotel", description = "Parámetros generales versionados; solo Administrador (RF-04)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no es Administrador",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class ParametroHotelRestController {

    private final ParametroHotelService parametroHotelService;

    public ParametroHotelRestController(ParametroHotelService parametroHotelService) {
        this.parametroHotelService = parametroHotelService;
    }

    @PostMapping
    @Operation(summary = "Crear nueva versión de parámetros",
            description = "No sobrescribe la versión anterior: crea una fila nueva vigente desde ahora. "
                    + "Las reservas existentes conservan su versión (RF-04).")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Versión creada",
                    content = @Content(schema = @Schema(implementation = ParametroHotelResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Ya existe una versión con la misma vigencia",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ParametroHotelResponseRest> crearVersion(
            @Valid @RequestBody ParametroHotelRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(ParametroHotelResponseRest::new,
                parametroHotelService.crearVersion(request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping("/vigente")
    @Operation(summary = "Consultar parámetros vigentes")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Versión vigente",
                    content = @Content(schema = @Schema(implementation = ParametroHotelResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "No hay parámetros configurados",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ParametroHotelResponseRest> obtenerVigente() {
        return ResponseEntity.ok(RespuestasRest.con(ParametroHotelResponseRest::new,
                parametroHotelService.obtenerVigente()));
    }

    @GetMapping
    @Operation(summary = "Historial de versiones",
            description = "Versiones de la más reciente a la más antigua, paginadas (page y size).")
    @ApiResponse(responseCode = "200", description = "Página del historial",
            content = @Content(schema = @Schema(implementation = ParametroHotelResponseRest.class)))
    public ResponseEntity<ParametroHotelResponseRest> listarHistorial(
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(ParametroHotelResponseRest::new,
                parametroHotelService.listarHistorial(pageable)));
    }
}
