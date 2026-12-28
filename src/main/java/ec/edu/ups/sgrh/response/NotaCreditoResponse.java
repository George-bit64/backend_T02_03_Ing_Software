package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Nota de crédito que anula una factura. El SRI es simulado: no tiene validez tributaria")
public record NotaCreditoResponse(
        @Schema(example = "2c7b1e94-8d5f-4a06-b3e1-f4a5b6c7d8e9") UUID id,
        @Schema(example = "5e2a9c47-1b3d-4f68-9a70-c1d2e3f4a5b6") UUID facturaId,
        @Schema(description = "ANULADA solo cuando la nota está AUTORIZADA; si no, AUTORIZADA",
                example = "ANULADA") String estadoFactura,
        @Schema(example = "Error en los datos del comprador") String motivo,
        @Schema(example = "2026-12-28T16:30:00-05:00") OffsetDateTime fechaEmision,
        @Schema(description = "PENDIENTE_ENVIO, AUTORIZADA o RECHAZADA", example = "AUTORIZADA") String estado,
        @Schema(description = "Simulado; nulo mientras no esté autorizada",
                example = "SIMULADO-9F86D081884C7D659A2FEAA0C55AD015A3BF4F1B", nullable = true)
        String numeroAutorizacion,
        @Schema(description = "Motivo del rechazo; solo en la respuesta de la operación que lo recibió, porque no "
                + "se guarda", example = "Rechazo simulado: el SRI no recibió este comprobante", nullable = true)
        String motivoRechazo) {

    /** Sin los motivos: pueden contener datos personales (RNF-07). */
    @Override
    public String toString() {
        return "NotaCreditoResponse{id=" + id + ", estado=" + estado + "}";
    }
}
