package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

@Schema(description = "Huéspedes de una habitación de la reserva")
public record CheckInHabitacionRequest(
        @Schema(description = "Id de una habitación de la reserva", example = "1f6b8d30-7c2e-4a95-b8d4-5e6f7a8b9c0d")
        @NotNull(message = "La habitación es obligatoria")
        UUID habitacionId,

        @Schema(description = "Huéspedes de la habitación, sin superar su capacidad")
        @NotEmpty(message = "Debe indicar al menos un huésped")
        List<@Valid @NotNull(message = "Los datos del huésped son obligatorios") HuespedRequest> huespedes) {
}
