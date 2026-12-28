package ec.edu.ups.sgrh.request;

import ec.edu.ups.sgrh.model.CanalReserva;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Schema(description = "Datos para crear una reserva (RF-11)")
public record ReservaRequest(
        @Schema(description = "Id del cliente", example = "5d2f8b10-6c3e-4a7d-9b41-0e8c7a6f5d21")
        @NotNull(message = "El cliente es obligatorio")
        UUID clienteId,

        @Schema(description = "Ids de las habitaciones, sin repetir",
                example = "[\"1f6b8d30-7c2e-4a95-b8d4-5e6f7a8b9c0d\"]")
        @NotEmpty(message = "Debe indicar al menos una habitación")
        List<@NotNull(message = "El id de la habitación es obligatorio") UUID> habitacionIds,

        @Schema(description = "Fecha de llegada; no puede ser anterior a hoy", example = "2027-07-10")
        @NotNull(message = "La fecha de llegada es obligatoria")
        LocalDate fechaLlegada,

        @Schema(description = "Fecha de salida; posterior a la llegada", example = "2027-07-12")
        @NotNull(message = "La fecha de salida es obligatoria")
        LocalDate fechaSalida,

        @Schema(description = "Adultos; al menos uno", example = "2")
        @NotNull(message = "El número de adultos es obligatorio")
        @PositiveOrZero(message = "El número de adultos no puede ser negativo")
        Integer adultos,

        @Schema(description = "Niños", example = "0")
        @NotNull(message = "El número de niños es obligatorio")
        @PositiveOrZero(message = "El número de niños no puede ser negativo")
        Integer ninos,

        @Schema(description = "Canal por el que llega la reserva", example = "TELEFONO")
        @NotNull(message = "El canal es obligatorio")
        CanalReserva canal,

        @Schema(description = "Observaciones, opcionales", example = "Llegan después de las 20:00", nullable = true)
        @Size(max = 1000, message = "Las observaciones admiten hasta 1000 caracteres")
        String observaciones,

        @Schema(description = "Anticipo, opcional. Si no se puede registrar, tampoco se crea la reserva",
                nullable = true)
        @Valid
        PagoRequest anticipo) {

    /** Sin observaciones: pueden contener datos personales (RNF-07). */
    @Override
    public String toString() {
        return "ReservaRequest{fechaLlegada=" + fechaLlegada + ", fechaSalida=" + fechaSalida + "}";
    }
}
