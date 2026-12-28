package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.ClienteRequest;
import ec.edu.ups.sgrh.response.ClienteResponseRest;
import ec.edu.ups.sgrh.response.HistorialClienteResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.ClienteService;
import ec.edu.ups.sgrh.service.HistorialClienteService;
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
@RequestMapping("/api/v1/clientes")
@PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
@Tag(name = "Clientes", description = "Registro, búsqueda y edición; Administrador y Recepcionista. "
        + "Historial, también Gerente (RF-05 a RF-08)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no es Administrador ni Recepcionista",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class ClienteRestController {

    private final ClienteService clienteService;
    private final HistorialClienteService historialClienteService;

    public ClienteRestController(ClienteService clienteService, HistorialClienteService historialClienteService) {
        this.clienteService = clienteService;
        this.historialClienteService = historialClienteService;
    }

    @PostMapping
    @Operation(summary = "Registrar cliente",
            description = "Valida el dígito verificador de cédula y RUC. El consentimiento debe ser true.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Cliente registrado",
                    content = @Content(schema = @Schema(implementation = ClienteResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos o sin consentimiento, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Ya existe un cliente con esa identificación",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "Cédula, RUC o pasaporte inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ClienteResponseRest> crear(
            @Valid @RequestBody ClienteRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(RespuestasRest.con(ClienteResponseRest::new,
                clienteService.crear(request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping
    @Operation(summary = "Listar o buscar clientes",
            description = "Listado paginado (page y size), ordenado por nombre. Con busqueda filtra por identificación "
                    + "o por nombres o razón social, con coincidencia parcial y sin distinguir mayúsculas ni tildes.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Página de clientes",
                    content = @Content(schema = @Schema(implementation = ClienteResponseRest.class)))
    })
    public ResponseEntity<ClienteResponseRest> listar(
            @Parameter(description = "Parte de la identificación o de los nombres", example = "prueba")
            @RequestParam(required = false) String busqueda,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(ClienteResponseRest::new,
                clienteService.listar(busqueda, pageable)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar cliente")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cliente encontrado",
                    content = @Content(schema = @Schema(implementation = ClienteResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El cliente no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ClienteResponseRest> obtener(
            @PathVariable UUID id) {
        return ResponseEntity.ok(RespuestasRest.con(ClienteResponseRest::new,
                clienteService.obtener(id)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Editar cliente",
            description = "También sirve para atender una rectificación de datos. El consentimiento debe seguir en true.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cliente actualizado",
                    content = @Content(schema = @Schema(implementation = ClienteResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Datos inválidos o sin consentimiento, un error por campo",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El cliente no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "409", description = "Ya existe un cliente con esa identificación",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "Cédula, RUC o pasaporte inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<ClienteResponseRest> actualizar(
            @PathVariable UUID id,
            @Valid @RequestBody ClienteRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(RespuestasRest.con(ClienteResponseRest::new,
                clienteService.actualizar(id, request, RespuestasRest.idUsuario(jwt))));
    }

    @GetMapping("/{id}/historial")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE', 'RECEPCIONISTA')")
    @Operation(summary = "Consultar historial de reservas",
            description = "Administrador, Gerente y Recepcionista. Todas las reservas del cliente, en cualquier estado, "
                    + "paginadas (page y size) y de la llegada más reciente a la más antigua. El valor facturado es el "
                    + "total de la factura AUTORIZADA de cada reserva, a nombre de quien sea. Los totales son los de "
                    + "todo el historial.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Historial del cliente, en un solo elemento de data",
                    content = @Content(schema = @Schema(implementation = HistorialClienteResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Id con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "403",
                    description = "Acceso no autorizado: el perfil no es Administrador, Gerente ni Recepcionista",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "404", description = "El cliente no existe",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<HistorialClienteResponseRest> historial(
            @PathVariable UUID id,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(HistorialClienteResponseRest::new,
                historialClienteService.obtener(id, pageable)));
    }
}
