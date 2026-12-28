package ec.edu.ups.sgrh.request;

import ec.edu.ups.sgrh.model.FormaPago;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * {@code operacion} es texto y no el enum para responder 400 con el campo "operacion" ante un valor
 * no admitido; el patrón debe coincidir con {@link ec.edu.ups.sgrh.model.OperacionContable}.
 */
@Schema(description = "Datos para crear o editar una regla contable (RF-03, RF-25)")
public record ReglaContableRequest(
        @Schema(description = "Operación que origina el asiento", example = "PAGO",
                allowableValues = {"PAGO", "GASTO"})
        @NotNull(message = "La operación es obligatoria")
        @Pattern(regexp = "PAGO|GASTO", message = "La operación debe ser PAGO o GASTO")
        String operacion,

        @Schema(description = "Forma de pago; nula si la regla no depende de ella", example = "EFECTIVO",
                nullable = true)
        FormaPago formaPago,

        @Schema(description = "Código de la cuenta del debe; activa, de movimiento y distinta a la del haber", example = "1.1.01")
        @NotBlank(message = "La cuenta del debe es obligatoria")
        @Size(max = 20, message = "La cuenta del debe admite hasta 20 caracteres")
        String cuentaDebeCodigo,

        @Schema(description = "Código de la cuenta del haber; activa, de movimiento y distinta a la del debe", example = "4.1.01")
        @NotBlank(message = "La cuenta del haber es obligatoria")
        @Size(max = 20, message = "La cuenta del haber admite hasta 20 caracteres")
        String cuentaHaberCodigo) {
}
