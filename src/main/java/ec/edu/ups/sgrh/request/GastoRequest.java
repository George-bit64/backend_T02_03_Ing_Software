package ec.edu.ups.sgrh.request;

import ec.edu.ups.sgrh.model.FormaPago;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Datos de un gasto operativo (RF-24)")
public record GastoRequest(
        @Schema(description = "Fecha del gasto y de su asiento; no posterior a hoy", example = "2026-12-28")
        @NotNull(message = "La fecha es obligatoria")
        LocalDate fecha,

        @Schema(example = "Lavandería Ejemplo")
        @NotBlank(message = "El proveedor es obligatorio")
        @Size(max = 150, message = "El proveedor admite hasta 150 caracteres")
        String proveedor,

        @Schema(example = "Lavado de sábanas")
        @NotBlank(message = "El concepto es obligatorio")
        @Size(max = 250, message = "El concepto admite hasta 250 caracteres")
        String concepto,

        @Schema(description = "Cuenta activa, de tipo GASTO y de movimiento", example = "5.1.01")
        @NotBlank(message = "La cuenta contable es obligatoria")
        @Size(max = 20, message = "La cuenta contable admite hasta 20 caracteres")
        String cuentaCodigo,

        @Schema(description = "Mayor que cero", example = "45.50")
        @NotNull(message = "El valor es obligatorio")
        @Digits(integer = 10, fraction = 2, message = "El valor admite hasta 10 enteros y 2 decimales")
        BigDecimal valor,

        @Schema(description = "Único por proveedor; aparece en el detalle del asiento", example = "001-002-000004512")
        @NotBlank(message = "El número de comprobante es obligatorio")
        @Size(max = 50, message = "El número de comprobante admite hasta 50 caracteres")
        String numeroComprobante,

        @Schema(description = "Decide la regla contable GASTO del asiento", example = "EFECTIVO")
        @NotNull(message = "La forma de pago es obligatoria")
        FormaPago formaPago) {

    /** Sin el proveedor ni el concepto (RNF-07). */
    @Override
    public String toString() {
        return "GastoRequest{fecha=" + fecha + ", cuentaCodigo=" + cuentaCodigo + ", valor=" + valor + "}";
    }
}
