package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Factura de una reserva. El SRI es simulado: no tiene validez tributaria")
public record FacturaResponse(
        @Schema(example = "5e2a9c47-1b3d-4f68-9a70-c1d2e3f4a5b6") UUID id,
        @Schema(example = "0c9d8e7f-6a5b-4c3d-8e2f-1a0b9c8d7e6f") UUID reservaId,
        @Schema(description = "Nulo si es a consumidor final", example = "7d1f0c3a-2b4e-4f60-8a91-b2c3d4e5f607",
                nullable = true) UUID clienteId,
        @Schema(example = "001-001-000000001") String numero,
        @Schema(example = "2026-12-28T11:30:00-05:00") OffsetDateTime fechaEmision,
        @Schema(example = "171.00") BigDecimal subtotal,
        @Schema(description = "Siempre 0.00", example = "0.00") BigDecimal descuento,
        @Schema(example = "25.65") BigDecimal iva,
        @Schema(example = "196.65") BigDecimal total,
        @Schema(description = "GENERADA, PENDIENTE_ENVIO, ERROR_ENVIO, AUTORIZADA, RECHAZADA o ANULADA",
                example = "AUTORIZADA") String estado,
        @Schema(description = "Simulado; nulo mientras no esté autorizada",
                example = "SIMULADO-9F86D081884C7D659A2FEAA0C55AD015A3BF4F1B", nullable = true)
        String numeroAutorizacion,
        @Schema(description = "Intentos de envío al SRI; el reenvío manual los reinicia", example = "1")
        int intentosEnvio,
        @Schema(description = "Motivo del rechazo; solo en la respuesta de la operación que lo recibió, porque no "
                + "se guarda", example = "Rechazo simulado: el SRI no recibió este comprobante", nullable = true)
        String motivoRechazo) {

    /** Sin el cliente ni el motivo: pueden contener datos personales (RNF-07). */
    @Override
    public String toString() {
        return "FacturaResponse{id=" + id + ", numero=" + numero + ", estado=" + estado + "}";
    }
}
