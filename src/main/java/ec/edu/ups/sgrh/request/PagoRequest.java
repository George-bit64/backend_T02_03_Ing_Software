package ec.edu.ups.sgrh.request;

import ec.edu.ups.sgrh.model.FormaPago;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Datos de un pago o anticipo (RF-21)")
public record PagoRequest(
        @Schema(description = "Forma de pago", example = "EFECTIVO")
        @NotNull(message = "La forma de pago es obligatoria")
        FormaPago formaPago,

        @Schema(description = "Valor pagado; mayor que cero y sin superar el saldo", example = "59.00")
        @NotNull(message = "El valor es obligatorio")
        @Digits(integer = 10, fraction = 2, message = "El valor admite hasta 10 enteros y 2 decimales")
        BigDecimal valor,

        @Schema(description = "Referencia, opcional; por ejemplo, el número de la transferencia",
                example = "TRF-004512", nullable = true)
        @Size(max = 100, message = "La referencia admite hasta 100 caracteres")
        String referencia) {

    /** Sin la referencia: puede contener datos personales (RNF-07). */
    @Override
    public String toString() {
        return "PagoRequest{formaPago=" + formaPago + ", valor=" + valor + "}";
    }
}
