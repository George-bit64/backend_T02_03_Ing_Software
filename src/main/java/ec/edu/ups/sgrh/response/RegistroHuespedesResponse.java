package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

@Schema(description = "Registro de huéspedes con check-in en un rango de fechas (RF-27)")
public record RegistroHuespedesResponse(
        @Schema(example = "2026-12-01") LocalDate desde,
        @Schema(example = "2026-12-31") LocalDate hasta,
        @Schema(description = "Por hora de entrada y habitación") List<HuespedRegistradoResponse> huespedes,
        @Schema(description = "Número de filas; quien se aloja dos veces cuenta dos veces", example = "1")
        int total) {

    /** Sin los huéspedes: son datos personales (RNF-07). */
    @Override
    public String toString() {
        return "RegistroHuespedesResponse{desde=" + desde + ", hasta=" + hasta + ", total=" + total + "}";
    }
}
