package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Precio de una noche, sin IVA")
public record NochePrecioResponse(
        @Schema(example = "2027-07-10") LocalDate fecha,
        @Schema(example = "85.50") BigDecimal precio) {
}
