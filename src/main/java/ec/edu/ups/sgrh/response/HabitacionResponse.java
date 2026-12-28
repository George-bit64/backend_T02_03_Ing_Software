package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Habitación")
public record HabitacionResponse(
        @Schema(example = "1f6b8d30-7c2e-4a95-b8d4-5e6f7a8b9c0d") UUID id,
        @Schema(example = "9a4c7e12-3b5d-4f60-8a71-c2d3e4f5a6b7") UUID tipoId,
        @Schema(example = "201") String numero,
        @Schema(example = "2") int piso,
        @Schema(description = "DISPONIBLE, OCUPADA, EN_LIMPIEZA o MANTENIMIENTO", example = "DISPONIBLE") String estado) {
}
