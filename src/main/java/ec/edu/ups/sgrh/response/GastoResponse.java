package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Gasto operativo")
public record GastoResponse(
        @Schema(example = "2f6b8c1d-3e4a-4b5c-8d9e-0f1a2b3c4d5e") UUID id,
        @Schema(example = "2026-12-28") LocalDate fecha,
        @Schema(example = "Lavandería Ejemplo") String proveedor,
        @Schema(example = "Lavado de sábanas") String concepto,
        @Schema(example = "5.1.01") String cuentaCodigo,
        @Schema(example = "45.50") BigDecimal valor,
        @Schema(example = "001-002-000004512") String numeroComprobante,
        @Schema(example = "EFECTIVO") String formaPago) {

    /** Sin el proveedor ni el concepto (RNF-07). */
    @Override
    public String toString() {
        return "GastoResponse{id=" + id + ", fecha=" + fecha + ", valor=" + valor + "}";
    }
}
