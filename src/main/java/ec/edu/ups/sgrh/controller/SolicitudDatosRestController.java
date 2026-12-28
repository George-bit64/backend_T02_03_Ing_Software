package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.SolicitudDatosRequest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.response.SolicitudDatosResponseRest;
import ec.edu.ups.sgrh.service.SolicitudDatosService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/clientes/{id}/solicitudes-datos")
@PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
@Tag(name = "Solicitudes de datos", description = "Eliminación o rectificación de datos personales; Administrador y Recepcionista (RF-08)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no es Administrador ni Recepcionista",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class SolicitudDatosRestController {

    private final SolicitudDatosService solicitudDatosService;

    public SolicitudDatosRestController(SolicitudDatosService solicitudDatosService) {
        this.solicitudDatosService = solicitudDatosService;
    }

    @PostMapping
    @Operation(summary = "Registrar solicitud",
            description = "Queda PENDIENTE con la fecha actual. Una eliminación solo se registra: no borra ni anonimiza datos.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Solicitud registrada",
                    content = @Content(schema = @Schema(implementation = SolicitudDatosResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos o id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El cliente no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<SolicitudDatosResponseRest> registrar(
            @PathVariable UUID id,
            @Valid @RequestBody SolicitudDatosRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(SolicitudDatosResponseRest::new,
                solicitudDatosService.registrar(id, request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @Operation(summary = "Listar solicitudes del cliente",
            description = "Listado paginado (page y size), de la más reciente a la más antigua.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de solicitudes",
                    content = @Content(schema = @Schema(implementation = SolicitudDatosResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El cliente no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<SolicitudDatosResponseRest> listar(
            @PathVariable UUID id,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(SolicitudDatosResponseRest::new,
                solicitudDatosService.listar(id, pageable)));
    }

    @PatchMapping("/{solicitudId}/atencion")
    @Operation(summary = "Marcar solicitud como atendida",
            description = "Solo cambia el estado a ATENDIDA. La rectificación se hace al editar el cliente.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Solicitud atendida",
                    content = @Content(schema = @Schema(implementation = SolicitudDatosResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "La solicitud no existe para ese cliente",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "La solicitud ya fue atendida",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<SolicitudDatosResponseRest> atender(
            @PathVariable UUID id,
            @PathVariable UUID solicitudId,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(SolicitudDatosResponseRest::new,
                solicitudDatosService.atender(id, solicitudId, RespuestasRest.idUsuario(jwt))));
    }
}
