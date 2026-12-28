package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Datos para crear o editar una tarifa (RF-09)")
public record TarifaRequest(
        @Schema(description = "Id del tipo de habitación", example = "9a4c7e12-3b5d-4f60-8a71-c2d3e4f5a6b7")
        @NotNull(message = "El tipo de habitación es obligatorio")
        UUID tipoId,

        @Schema(description = "Temporada, texto libre", example = "Alta")
        @NotBlank(message = "La temporada es obligatoria")
        @Size(max = 100, message = "La temporada admite hasta 100 caracteres")
        String temporada,

        @Schema(description = "Primer día de vigencia, incluido", example = "2027-07-01")
        @NotNull(message = "La fecha de inicio es obligatoria")
        LocalDate fechaInicio,

        @Schema(description = "Último día de vigencia, incluido", example = "2027-08-31")
        @NotNull(message = "La fecha de fin es obligatoria")
        LocalDate fechaFin,

        @Schema(description = "Precio por noche, sin IVA", example = "85.50")
        @NotNull(message = "El precio por noche es obligatorio")
        @DecimalMin(value = "0.01", message = "El precio por noche debe ser mayor que cero")
        @Digits(integer = 10, fraction = 2,
                message = "El precio por noche admite hasta 10 enteros y 2 decimales")
        BigDecimal precioNoche) {
}
