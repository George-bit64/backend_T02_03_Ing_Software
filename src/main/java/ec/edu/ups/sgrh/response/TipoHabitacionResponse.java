package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Tipo de habitación")
public record TipoHabitacionResponse(
        @Schema(example = "9a4c7e12-3b5d-4f60-8a71-c2d3e4f5a6b7") UUID id,
        @Schema(example = "Doble") String nombre,
        @Schema(example = "2") int capacidadMaxima,
        @Schema(example = "Dos camas, baño privado y vista al patio") String descripcion) {
}
