package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Libro diario de un rango de fechas (RF-26)")
public record LibroDiarioResponse(
        @Schema(example = "2026-12-01") LocalDate desde,
        @Schema(example = "2026-12-31") LocalDate hasta,
        @Schema(description = "Por fecha, número de asiento y orden de la línea") List<LineaDiarioResponse> lineas,
        @Schema(description = "Suma del debe de todas las líneas", example = "104.50") BigDecimal totalDebe,
        @Schema(description = "Suma del haber de todas las líneas", example = "104.50") BigDecimal totalHaber) {
}
