package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Regla contable")
public record ReglaContableResponse(
        @Schema(example = "7b1e4c52-0d3a-4f86-8a55-2c9d1e6f7a80") UUID id,
        @Schema(example = "PAGO", allowableValues = {"PAGO", "GASTO"}) String operacion,
        @Schema(description = "Nula si la regla no depende de la forma de pago", example = "EFECTIVO",
                nullable = true) String formaPago,
        @Schema(example = "1.1.01") String cuentaDebeCodigo,
        @Schema(example = "4.1.01") String cuentaHaberCodigo) {
}
