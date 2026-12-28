package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos para cancelar una reserva (RF-15)")
public record CancelacionRequest(
        @Schema(description = "Motivo de la cancelación", example = "Cambio de planes")
        @NotBlank(message = "El motivo es obligatorio")
        @Size(max = 500, message = "El motivo admite hasta 500 caracteres")
        String motivo,

        @Schema(description = "Con true no se cobra penalidad; solo Administrador o Gerente. Por defecto, false",
                example = "false", nullable = true)
        Boolean sinPenalidad) {

    /** Sin el motivo: puede contener datos personales (RNF-07). */
    @Override
    public String toString() {
        return "CancelacionRequest{sinPenalidad=" + sinPenalidad + "}";
    }
}
