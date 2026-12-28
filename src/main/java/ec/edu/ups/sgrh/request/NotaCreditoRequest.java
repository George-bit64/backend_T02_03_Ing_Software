package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos para anular una factura con una nota de crédito (RF-22)")
public record NotaCreditoRequest(
        @Schema(description = "Motivo de la anulación", example = "Error en los datos del comprador")
        @NotBlank(message = "El motivo es obligatorio")
        @Size(max = 500, message = "El motivo admite hasta 500 caracteres")
        String motivo) {

    /** Sin el motivo: puede contener datos personales (RNF-07). */
    @Override
    public String toString() {
        return "NotaCreditoRequest{}";
    }
}
