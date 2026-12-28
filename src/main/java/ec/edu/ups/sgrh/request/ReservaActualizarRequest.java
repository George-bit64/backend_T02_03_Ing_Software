package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Schema(description = "Datos para modificar una reserva no iniciada (RF-14)")
public record ReservaActualizarRequest(
        @Schema(description = "Ids de todas las habitaciones que tendrá la reserva, sin repetir",
                example = "[\"1f6b8d30-7c2e-4a95-b8d4-5e6f7a8b9c0d\"]")
        @NotEmpty(message = "Debe indicar al menos una habitación")
        List<@NotNull(message = "El id de la habitación es obligatorio") UUID> habitacionIds,

        @Schema(description = "Fecha de llegada; no puede ser anterior a hoy", example = "2027-07-11")
        @NotNull(message = "La fecha de llegada es obligatoria")
        LocalDate fechaLlegada,

        @Schema(description = "Fecha de salida; posterior a la llegada", example = "2027-07-14")
        @NotNull(message = "La fecha de salida es obligatoria")
        LocalDate fechaSalida,

        @Schema(description = "Adultos; al menos uno", example = "2")
        @NotNull(message = "El número de adultos es obligatorio")
        @PositiveOrZero(message = "El número de adultos no puede ser negativo")
        Integer adultos,

        @Schema(description = "Niños", example = "0")
        @NotNull(message = "El número de niños es obligatorio")
        @PositiveOrZero(message = "El número de niños no puede ser negativo")
        Integer ninos) {
}
