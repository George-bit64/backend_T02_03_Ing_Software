package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Versión de los parámetros generales del hotel")
public record ParametroHotelResponse(
        @Schema(example = "7a1b2c3d-4e5f-6789-abcd-ef0123456789") UUID id,
        @Schema(description = "Usuario que configuró esta versión", example = "00000000-0000-0000-0000-000000000001")
        UUID usuarioId,
        @Schema(description = "Inicio de vigencia", example = "2026-12-21T18:30:00-05:00") OffsetDateTime vigenteDesde,
        @Schema(example = "Hotel Andino") String nombreHotel,
        @Schema(example = "0190012345001") String ruc,
        @Schema(example = "15.00") BigDecimal porcentajeIva,
        @Schema(example = "14:00:00", type = "string", format = "time") LocalTime horaCheckIn,
        @Schema(example = "12:00:00", type = "string", format = "time") LocalTime horaCheckOut,
        @Schema(example = "48") int horasSinPenalidad,
        @Schema(example = "50.00") BigDecimal porcentajePenalidad,
        @Schema(example = "30.00") BigDecimal porcentajeAnticipo,
        @Schema(example = "50.00") BigDecimal maxConsumidorFinal) {
}
