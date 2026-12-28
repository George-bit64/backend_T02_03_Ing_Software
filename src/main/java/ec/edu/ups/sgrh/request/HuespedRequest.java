package ec.edu.ups.sgrh.request;

import ec.edu.ups.sgrh.model.TipoIdentificacion;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos de un huésped (RF-17)")
public record HuespedRequest(
        @Schema(description = "Tipo de identificación", example = "CEDULA",
                allowableValues = {"CEDULA", "PASAPORTE"})
        @NotNull(message = "El tipo de identificación es obligatorio")
        TipoIdentificacion tipoIdentificacion,

        @Schema(description = "Cédula con dígito verificador válido, o pasaporte alfanumérico",
                example = "0102030400")
        @NotBlank(message = "La identificación es obligatoria")
        @Size(max = 20, message = "La identificación admite hasta 20 caracteres")
        String identificacion,

        @Schema(description = "Nombres y apellidos", example = "Ana Prueba Ejemplo")
        @NotBlank(message = "Los nombres son obligatorios")
        @Size(max = 200, message = "Los nombres admiten hasta 200 caracteres")
        String nombres,

        @Schema(description = "Nacionalidad", example = "Ecuatoriana")
        @NotBlank(message = "La nacionalidad es obligatoria")
        @Size(max = 60, message = "La nacionalidad admite hasta 60 caracteres")
        String nacionalidad,

        @Schema(description = "Titular de la reserva; exactamente uno. Por defecto, false", example = "true",
                nullable = true)
        Boolean titular) {

    /** Sin datos personales (RNF-07). */
    @Override
    public String toString() {
        return "HuespedRequest{tipoIdentificacion=" + tipoIdentificacion + "}";
    }
}
