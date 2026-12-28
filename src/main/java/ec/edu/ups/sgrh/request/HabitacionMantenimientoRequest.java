package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Inicia o termina el mantenimiento de una habitación")
public record HabitacionMantenimientoRequest(
        @Schema(description = "true: DISPONIBLE a MANTENIMIENTO; false: MANTENIMIENTO a DISPONIBLE", example = "true")
        @NotNull(message = "Debe indicar si la habitación entra en mantenimiento")
        Boolean mantenimiento) {
}
