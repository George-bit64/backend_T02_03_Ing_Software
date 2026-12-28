package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Tarifa por noche")
public record TarifaResponse(
        @Schema(example = "e7d5c3b1-4a69-4872-9f0e-8d7c6b5a4f3e") UUID id,
        @Schema(example = "9a4c7e12-3b5d-4f60-8a71-c2d3e4f5a6b7") UUID tipoId,
        @Schema(example = "Alta") String temporada,
        @Schema(description = "Primer día, incluido", example = "2027-07-01") LocalDate fechaInicio,
        @Schema(description = "Último día, incluido", example = "2027-08-31") LocalDate fechaFin,
        @Schema(description = "Sin IVA", example = "85.50") BigDecimal precioNoche) {
}
