package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Ocupación de un periodo. Importes sin IVA")
public record OcupacionPeriodoResponse(
        @Schema(description = "Día (aaaa-mm-dd) o mes (aaaa-mm); un mes solo cuenta sus días dentro del rango",
                example = "2026-12-28", nullable = true) String periodo,
        @Schema(description = "Habitaciones-noche de reservas EN_CURSO, y de FINALIZADA las anteriores a la "
                + "fecha del check-out", example = "20")
        long ocupadas,
        @Schema(description = "Habitaciones del hotel por cada día del periodo", example = "40") long disponibles,
        @Schema(description = "Ocupadas / disponibles x 100", example = "50.00") BigDecimal porcentajeOcupacion,
        @Schema(description = "Suma de los precios de las noches ocupadas", example = "1200.00")
        BigDecimal ingresoNoches,
        @Schema(description = "Ingreso de las noches / ocupadas", example = "60.00") BigDecimal tarifaPromedio,
        @Schema(description = "Ingreso de las noches / disponibles", example = "30.00")
        BigDecimal ingresoPorHabitacionDisponible) {
}
