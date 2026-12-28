package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Schema(description = "Habitación disponible con el costo de la estadía")
public record DisponibilidadResponse(
        @Schema(example = "1f6b8d30-7c2e-4a95-b8d4-5e6f7a8b9c0d") UUID habitacionId,
        @Schema(example = "201") String numero,
        @Schema(example = "2") int piso,
        @Schema(description = "Tipo de habitación", example = "Doble") String tipo,
        @Schema(example = "2") int capacidadMaxima,
        @Schema(description = "Precio de cada noche") List<NochePrecioResponse> noches,
        @Schema(description = "Suma de las noches, sin IVA", example = "171.00") BigDecimal subtotal,
        @Schema(example = "15.00") BigDecimal porcentajeIva,
        @Schema(example = "25.65") BigDecimal iva,
        @Schema(description = "Subtotal más IVA", example = "196.65") BigDecimal total) {
}
