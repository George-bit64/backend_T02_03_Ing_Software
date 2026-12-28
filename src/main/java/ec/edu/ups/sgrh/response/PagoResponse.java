package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Pago de una reserva")
public record PagoResponse(
        @Schema(example = "b3c1d2e4-5f60-4718-92a3-b4c5d6e7f809") UUID id,
        @Schema(example = "0c9d8e7f-6a5b-4c3d-8e2f-1a0b9c8d7e6f") UUID reservaId,
        @Schema(description = "Usuario que cobró", example = "00000000-0000-0000-0000-000000000001") UUID usuarioId,
        @Schema(example = "EFECTIVO") String formaPago,
        @Schema(example = "59.00") BigDecimal valor,
        @Schema(example = "2026-12-28T10:30:00-05:00") OffsetDateTime fecha,
        @Schema(description = "Vacía si no se indicó", example = "TRF-004512") String referencia,
        @Schema(description = "Estado actual de la reserva", example = "CONFIRMADA") String estadoReserva,
        @Schema(description = "Total actual de la reserva, con IVA", example = "196.65") BigDecimal totalReserva,
        @Schema(description = "Saldo actual de la reserva, después de todos sus pagos", example = "137.65")
        BigDecimal saldoReserva) {

    /** Sin la referencia: puede contener datos personales (RNF-07). */
    @Override
    public String toString() {
        return "PagoResponse{id=" + id + ", formaPago=" + formaPago + ", valor=" + valor + "}";
    }
}
