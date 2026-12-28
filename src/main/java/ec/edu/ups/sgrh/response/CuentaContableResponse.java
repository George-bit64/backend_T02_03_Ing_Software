package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Cuenta del plan de cuentas")
public record CuentaContableResponse(
        @Schema(example = "1.1.01") String codigo,
        @Schema(description = "Nulo si es una cuenta raíz", example = "1.1", nullable = true) String cuentaPadreCodigo,
        @Schema(example = "Caja general") String nombre,
        @Schema(example = "ACTIVO") String tipo,
        @Schema(description = "Admite asientos y gastos", example = "true") boolean esMovimiento,
        @Schema(example = "true") boolean activo) {
}
