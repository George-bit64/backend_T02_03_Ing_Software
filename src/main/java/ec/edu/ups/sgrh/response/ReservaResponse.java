package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Schema(description = "Reserva")
public record ReservaResponse(
        @Schema(example = "0c9d8e7f-6a5b-4c3d-8e2f-1a0b9c8d7e6f") UUID id,
        @Schema(description = "Código único para el cliente", example = "RES-7K3M9QXT") String codigo,
        @Schema(example = "PENDIENTE") String estado,
        @Schema(example = "5d2f8b10-6c3e-4a7d-9b41-0e8c7a6f5d21") UUID clienteId,
        @Schema(example = "2027-07-10") LocalDate fechaLlegada,
        @Schema(example = "2027-07-12") LocalDate fechaSalida,
        @Schema(example = "2") int adultos,
        @Schema(example = "0") int ninos,
        @Schema(example = "TELEFONO") String canal,
        @Schema(description = "Vacío si no hay", example = "Llegan después de las 20:00") String observaciones,
        List<ReservaHabitacionResponse> habitaciones,
        @Schema(description = "Suma de las noches, sin IVA", example = "171.00") BigDecimal subtotal,
        @Schema(example = "15.00") BigDecimal porcentajeIva,
        @Schema(example = "25.65") BigDecimal iva,
        @Schema(description = "Subtotal más IVA", example = "196.65") BigDecimal total,
        @Schema(description = "Total menos los pagos", example = "196.65") BigDecimal saldo,
        @Schema(description = "Fecha y hora del check-in; nula si no se ha hecho",
                example = "2027-07-10T15:10:00-05:00", nullable = true) OffsetDateTime checkIn,
        @Schema(description = "Fecha y hora del check-out; nula si no se ha hecho",
                example = "2027-07-12T11:20:00-05:00", nullable = true) OffsetDateTime checkOut,
        @Schema(description = "Advertencia de la operación; nula si no hay",
                example = "Lo pagado (30.00) no alcanza el anticipo mínimo (59.00); la reserva sigue CONFIRMADA",
                nullable = true) String aviso) {

    /** Sin observaciones: pueden contener datos personales (RNF-07). */
    @Override
    public String toString() {
        return "ReservaResponse{id=" + id + ", codigo=" + codigo + ", estado=" + estado + "}";
    }
}
