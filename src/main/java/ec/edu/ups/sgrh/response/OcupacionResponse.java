package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

@Schema(description = "Registro de ocupación de un rango de fechas (RF-28)")
public record OcupacionResponse(
        @Schema(example = "2026-12-01") LocalDate desde,
        @Schema(example = "2026-12-28") LocalDate hasta,
        @Schema(example = "DIARIA", allowableValues = {"DIARIA", "MENSUAL"}) String agrupacion,
        @Schema(description = "Una fila por día o por mes, también sin ocupación") List<OcupacionPeriodoResponse> periodos,
        @Schema(description = "Calculado sobre las sumas del rango; su periodo es nulo") OcupacionPeriodoResponse total) {
}
