package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos para crear o editar un tipo de habitación (RF-09)")
public record TipoHabitacionRequest(
        @Schema(description = "Nombre único, sin distinguir mayúsculas", example = "Doble")
        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 100, message = "El nombre admite hasta 100 caracteres")
        String nombre,

        @Schema(description = "Huéspedes que admite, entre adultos y niños", example = "2")
        @NotNull(message = "La capacidad máxima es obligatoria")
        @Positive(message = "La capacidad máxima debe ser mayor que cero")
        Integer capacidadMaxima,

        @Schema(description = "Descripción", example = "Dos camas, baño privado y vista al patio")
        @NotBlank(message = "La descripción es obligatoria")
        @Size(max = 1000, message = "La descripción admite hasta 1000 caracteres")
        String descripcion) {
}
