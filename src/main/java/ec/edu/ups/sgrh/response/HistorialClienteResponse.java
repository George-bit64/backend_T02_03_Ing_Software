package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Historial de reservas de un cliente (RF-07)")
public record HistorialClienteResponse(
        @Schema(description = "Página de reservas, de la llegada más reciente a la más antigua")
        List<HistorialReservaResponse> reservas,
        @Schema(description = "Reservas de todo el historial, no solo de la página", example = "12")
        long totalReservas,
        @Schema(description = "Reservas en NO_SHOW de todo el historial", example = "1") long totalNoShow,
        @Schema(description = "Suma del valor facturado de todo el historial", example = "1380.00")
        BigDecimal totalFacturado) {
}
