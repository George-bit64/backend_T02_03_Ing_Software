package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Schema(description = "Habitación de una reserva")
public record ReservaHabitacionResponse(
        @Schema(example = "1f6b8d30-7c2e-4a95-b8d4-5e6f7a8b9c0d") UUID habitacionId,
        @Schema(example = "201") String numero,
        @Schema(description = "Tipo de habitación", example = "Doble") String tipo,
        @Schema(description = "Precio guardado de cada noche") List<NochePrecioResponse> noches,
        @Schema(description = "Suma de las noches, sin IVA", example = "171.00") BigDecimal subtotal) {
}
