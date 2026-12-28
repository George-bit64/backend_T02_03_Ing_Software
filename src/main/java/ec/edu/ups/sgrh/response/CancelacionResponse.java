package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Cancelación de una reserva")
public record CancelacionResponse(
        @Schema(example = "0c9d8e7f-6a5b-4c3d-8e2f-1a0b9c8d7e6f") UUID reservaId,
        @Schema(description = "Código de la reserva", example = "RES-7K3M9QXT") String codigo,
        @Schema(example = "CANCELADA") String estado,
        @Schema(description = "Usuario que canceló", example = "00000000-0000-0000-0000-000000000001") UUID usuarioId,
        @Schema(example = "2026-12-28T10:30:00-05:00") OffsetDateTime fechaHora,
        @Schema(example = "Cambio de planes") String motivo,
        @Schema(description = "Total pagado hasta la cancelación", example = "59.00") BigDecimal pagado,
        @Schema(description = "Penalidad calculada sobre lo pagado; cero si no aplica", example = "29.50")
        BigDecimal valorPenalidad) {

    /** Sin el motivo: puede contener datos personales (RNF-07). */
    @Override
    public String toString() {
        return "CancelacionResponse{reservaId=" + reservaId + ", valorPenalidad=" + valorPenalidad + "}";
    }
}
