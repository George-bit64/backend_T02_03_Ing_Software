package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

@Schema(description = "Datos del check-in (RF-17)")
public record CheckInRequest(
        @Schema(description = "Huéspedes por habitación, con exactamente un titular en toda la reserva")
        @NotEmpty(message = "Debe indicar los huéspedes de al menos una habitación")
        List<@Valid @NotNull(message = "La habitación es obligatoria") CheckInHabitacionRequest> habitaciones) {
}
