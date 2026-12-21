package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.UsuarioActivacionRequest;
import ec.edu.ups.sgrh.request.UsuarioActualizarRequest;
import ec.edu.ups.sgrh.request.UsuarioCrearRequest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.response.UsuarioResponseRest;
import ec.edu.ups.sgrh.service.UsuarioService;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/usuarios")
@PreAuthorize("hasRole('ADMINISTRADOR')")
@Tag(name = "Usuarios", description = "Gestión de usuarios y perfiles; solo Administrador (RF-01, RF-02, RNF-04)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no es Administrador",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class UsuarioRestController {

    private final UsuarioService usuarioService;

    public UsuarioRestController(UsuarioService usuarioService) {
        this.usuarioService = usuarioService;
    }

    @PostMapping
    @Operation(summary = "Crear usuario", description = "La contraseña se guarda con BCrypt (mínimo 8 caracteres).")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Usuario creado",
                    content = @Content(schema = @Schema(implementation = UsuarioResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Cédula o nombre de usuario duplicado",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "Contraseña de menos de 8 caracteres",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<UsuarioResponseRest> crear(@Valid @RequestBody UsuarioCrearRequest request,
                                                     @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(UsuarioResponseRest::new,
                usuarioService.crear(request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @Operation(summary = "Listar usuarios", description = "Listado paginado (page y size), ordenado por nombre de usuario.")
    @ApiResponse(responseCode = "200", description = "Página de usuarios",
            content = @Content(schema = @Schema(implementation = UsuarioResponseRest.class)))
    public ResponseEntity<UsuarioResponseRest> listar(
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(UsuarioResponseRest::new, usuarioService.listar(pageable)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar usuario")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Usuario encontrado",
                    content = @Content(schema = @Schema(implementation = UsuarioResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El usuario no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<UsuarioResponseRest> obtener(@PathVariable UUID id) {
        return ResponseEntity.ok(RespuestasRest.con(UsuarioResponseRest::new, usuarioService.obtener(id)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Editar usuario", description = "Si se envía clave, se reemplaza la contraseña.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Usuario actualizado",
                    content = @Content(schema = @Schema(implementation = UsuarioResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El usuario no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Cédula o nombre de usuario duplicado; dejaría el "
                    + "sistema sin un Administrador activo; o se intenta modificar al usuario técnico sistema",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "Contraseña de menos de 8 caracteres",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<UsuarioResponseRest> actualizar(@PathVariable UUID id,
                                                          @Valid @RequestBody UsuarioActualizarRequest request,
                                                          @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(UsuarioResponseRest::new,
                usuarioService.actualizar(id, request, RespuestasRest.idUsuario(jwt))));
    }

    @PatchMapping("/{id}/activacion")
    @Operation(summary = "Activar o desactivar usuario", description = "Un usuario inactivo no puede iniciar sesión.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Estado actualizado",
                    content = @Content(schema = @Schema(implementation = UsuarioResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El usuario no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Dejaría el sistema sin un Administrador activo, "
                    + "o se intenta modificar al usuario técnico sistema",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<UsuarioResponseRest> cambiarActivo(@PathVariable UUID id,
                                                             @Valid @RequestBody UsuarioActivacionRequest request,
                                                             @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(UsuarioResponseRest::new,
                usuarioService.cambiarActivo(id, request.activo(), RespuestasRest.idUsuario(jwt))));
    }

    @PatchMapping("/{id}/desbloqueo")
    @Operation(summary = "Desbloquear usuario", description = "Reinicia los intentos fallidos (RNF-04).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Usuario desbloqueado",
                    content = @Content(schema = @Schema(implementation = UsuarioResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El usuario no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Se intenta modificar al usuario técnico sistema",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<UsuarioResponseRest> desbloquear(@PathVariable UUID id,
                                                           @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(UsuarioResponseRest::new,
                usuarioService.desbloquear(id, RespuestasRest.idUsuario(jwt))));
    }
}
