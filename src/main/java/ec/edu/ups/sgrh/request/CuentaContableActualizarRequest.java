package ec.edu.ups.sgrh.request;

import ec.edu.ups.sgrh.model.TipoCuenta;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos para editar una cuenta contable; el código no se puede cambiar (RF-03)")
public record CuentaContableActualizarRequest(
        @Schema(description = "Código de la cuenta padre; nulo si es una cuenta raíz", example = "1.1",
                nullable = true)
        @Size(max = 20, message = "El código de la cuenta padre admite hasta 20 caracteres")
        String cuentaPadreCodigo,

        @Schema(description = "Nombre de la cuenta", example = "Caja general")
        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 150, message = "El nombre admite hasta 150 caracteres")
        String nombre,

        @Schema(description = "Tipo de cuenta", example = "ACTIVO")
        @NotNull(message = "El tipo es obligatorio")
        TipoCuenta tipo,

        @Schema(description = "true si la cuenta admite asientos y gastos", example = "true")
        @NotNull(message = "Debe indicar si la cuenta es de movimiento")
        Boolean esMovimiento) {
}
