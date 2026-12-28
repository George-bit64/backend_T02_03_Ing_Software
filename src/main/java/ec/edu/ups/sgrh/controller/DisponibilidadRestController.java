package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.response.DisponibilidadResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.DisponibilidadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/disponibilidad")
@PreAuthorize("hasAnyRole('ADMINISTRADOR', 'RECEPCIONISTA')")
@Tag(name = "Disponibilidad", description = "Habitaciones libres con su precio; Administrador y Recepcionista (RF-10)")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class DisponibilidadRestController {

    private final DisponibilidadService disponibilidadService;

    public DisponibilidadRestController(DisponibilidadService disponibilidadService) {
        this.disponibilidadService = disponibilidadService;
    }

    @GetMapping
    @Operation(summary = "Consultar disponibilidad",
            description = "Habitaciones libres, fuera de mantenimiento y con tarifa para todas las noches, "
                    + "ordenadas por piso y número (page y size). Incluye las que no alcanzan por sí solas para "
                    + "todos los huéspedes, porque se pueden combinar; si ni todas juntas alcanzan, devuelve una "
                    + "lista vacía. Los importes son por habitación.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Habitaciones disponibles",
                    content = @Content(schema = @Schema(implementation = DisponibilidadResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Parámetro ausente o con formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422",
                    description = "Llegada anterior a hoy, salida no posterior a la llegada, o el hotel no "
                    + "tiene parámetros configurados",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<DisponibilidadResponseRest> consultar(
            @Parameter(description = "Fecha de llegada", example = "2027-07-10")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate llegada,
            @Parameter(description = "Fecha de salida", example = "2027-07-12")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate salida,
            @Parameter(description = "Adultos y niños", example = "2")
            @RequestParam @Positive(message = "Debe haber al menos un huésped") int huespedes,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(RespuestasRest.con(DisponibilidadResponseRest::new,
                disponibilidadService.consultar(llegada, salida, huespedes, pageable)));
    }
}
