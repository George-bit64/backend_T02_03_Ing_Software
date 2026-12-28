package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Reserva en el historial de un cliente")
public record HistorialReservaResponse(
        @Schema(example = "RES-7K2M9QXA") String codigo,
        @Schema(example = "2026-12-28") LocalDate fechaLlegada,
        @Schema(example = "2026-12-30") LocalDate fechaSalida,
        @Schema(description = "Números de habitación", example = "[\"101\", \"102\"]") List<String> habitaciones,
        @Schema(example = "FINALIZADA", allowableValues = {"PENDIENTE", "CONFIRMADA", "EN_CURSO", "FINALIZADA",
                "CANCELADA", "NO_SHOW"}) String estado,
        @Schema(description = "Total de su factura AUTORIZADA; 0.00 si no tiene", example = "115.00")
        BigDecimal valorFacturado) {
}
