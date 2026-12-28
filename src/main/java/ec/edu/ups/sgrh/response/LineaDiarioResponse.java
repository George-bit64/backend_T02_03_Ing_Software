package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Línea de un asiento en el libro diario")
public record LineaDiarioResponse(
        @Schema(description = "Fecha del asiento", example = "2026-12-28") LocalDate fecha,
        @Schema(example = "125") int numeroAsiento,
        @Schema(example = "1.1.01") String cuentaCodigo,
        @Schema(example = "Caja") String cuentaNombre,
        @Schema(example = "Pago de la reserva RES-7K2M9QXA") String detalle,
        @Schema(example = "59.00") BigDecimal debe,
        @Schema(example = "0.00") BigDecimal haber) {
}
