package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

@Schema(description = "Datos para crear o editar una habitación (RF-09); el estado no se envía")
public record HabitacionRequest(
        @Schema(description = "Id del tipo de habitación", example = "9a4c7e12-3b5d-4f60-8a71-c2d3e4f5a6b7")
        @NotNull(message = "El tipo de habitación es obligatorio")
        UUID tipoId,

        @Schema(description = "Número único de la habitación", example = "201")
        @NotBlank(message = "El número es obligatorio")
        @Size(max = 10, message = "El número admite hasta 10 caracteres")
        String numero,

        @Schema(description = "Piso", example = "2")
        @NotNull(message = "El piso es obligatorio")
        Integer piso) {
}
