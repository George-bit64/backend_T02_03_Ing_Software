package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.OffsetDateTime;

@Schema(description = "Huésped alojado en una habitación")
public record HuespedRegistradoResponse(
        @Schema(example = "CEDULA", allowableValues = {"CEDULA", "PASAPORTE"}) String tipoIdentificacion,
        @Schema(example = "0102030400") String identificacion,
        @Schema(example = "Ana Ejemplo") String nombres,
        @Schema(example = "Ecuatoriana") String nacionalidad,
        @Schema(description = "Número de la habitación", example = "101") String habitacion,
        @Schema(description = "Fecha y hora reales del check-in", example = "2026-12-28T15:10:00-05:00")
        OffsetDateTime entrada,
        @Schema(description = "Fecha y hora reales del check-out; nula si sigue alojado",
                example = "2026-12-30T11:20:00-05:00", nullable = true) OffsetDateTime salida,
        @Schema(description = "Fecha de salida de la reserva", example = "2026-12-30") LocalDate salidaPrevista) {

    /** Sin los datos del huésped (RNF-07). */
    @Override
    public String toString() {
        return "HuespedRegistradoResponse{habitacion=" + habitacion + ", entrada=" + entrada + "}";
    }
}
