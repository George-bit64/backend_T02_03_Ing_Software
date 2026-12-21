package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalTime;

@Schema(description = "Nueva versión de los parámetros generales del hotel (RF-04)")
public record ParametroHotelRequest(
        @Schema(description = "Nombre comercial del hotel", example = "Hotel Andino")
        @NotBlank(message = "El nombre del hotel es obligatorio")
        @Size(max = 150, message = "El nombre del hotel admite hasta 150 caracteres")
        String nombreHotel,

        @Schema(description = "RUC de 13 dígitos", example = "0190012345001")
        @NotBlank(message = "El RUC es obligatorio")
        @Pattern(regexp = "\\d{13}", message = "El RUC debe tener 13 dígitos")
        String ruc,

        @Schema(description = "Porcentaje de IVA", example = "15.00")
        @NotNull(message = "El porcentaje de IVA es obligatorio")
        @DecimalMin(value = "0.00", message = "El porcentaje de IVA no puede ser negativo")
        @DecimalMax(value = "100.00", message = "El porcentaje de IVA no puede superar 100")
        @Digits(integer = 3, fraction = 2, message = "El porcentaje de IVA admite 2 decimales")
        BigDecimal porcentajeIva,

        @Schema(description = "Hora de check-in", example = "14:00:00", type = "string", format = "time")
        @NotNull(message = "La hora de check-in es obligatoria")
        LocalTime horaCheckIn,

        @Schema(description = "Hora de check-out", example = "12:00:00", type = "string", format = "time")
        @NotNull(message = "La hora de check-out es obligatoria")
        LocalTime horaCheckOut,

        @Schema(description = "Horas antes de la llegada en las que se puede cancelar sin penalidad", example = "48")
        @NotNull(message = "Las horas sin penalidad son obligatorias")
        @Min(value = 0, message = "Las horas sin penalidad no pueden ser negativas")
        Integer horasSinPenalidad,

        @Schema(description = "Porcentaje de penalidad sobre el anticipo", example = "50.00")
        @NotNull(message = "El porcentaje de penalidad es obligatorio")
        @DecimalMin(value = "0.00", message = "El porcentaje de penalidad no puede ser negativo")
        @DecimalMax(value = "100.00", message = "El porcentaje de penalidad no puede superar 100")
        @Digits(integer = 3, fraction = 2, message = "El porcentaje de penalidad admite 2 decimales")
        BigDecimal porcentajePenalidad,

        @Schema(description = "Porcentaje de anticipo para confirmar (RN-04); 30.00 si se omite",
                example = "30.00", nullable = true)
        @DecimalMin(value = "0.00", message = "El porcentaje de anticipo no puede ser negativo")
        @DecimalMax(value = "100.00", message = "El porcentaje de anticipo no puede superar 100")
        @Digits(integer = 3, fraction = 2, message = "El porcentaje de anticipo admite 2 decimales")
        BigDecimal porcentajeAnticipo,

        @Schema(description = "Monto máximo de una factura a consumidor final (RN-06)", example = "50.00")
        @NotNull(message = "El monto máximo a consumidor final es obligatorio")
        @DecimalMin(value = "0.00", message = "El monto máximo a consumidor final no puede ser negativo")
        @Digits(integer = 10, fraction = 2, message = "El monto máximo admite 10 enteros y 2 decimales")
        BigDecimal maxConsumidorFinal) {
}
