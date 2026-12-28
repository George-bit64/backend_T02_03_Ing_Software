package ec.edu.ups.sgrh.request;

import ec.edu.ups.sgrh.model.TipoIdentificacion;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos para crear o editar un cliente (RF-05, RF-06, RF-08)")
public record ClienteRequest(
        @Schema(description = "Tipo de identificación", example = "CEDULA")
        @NotNull(message = "El tipo de identificación es obligatorio")
        TipoIdentificacion tipoIdentificacion,

        @Schema(description = "Cédula o RUC con dígito verificador válido, o pasaporte alfanumérico",
                example = "0102030400")
        @NotBlank(message = "La identificación es obligatoria")
        @Size(max = 20, message = "La identificación admite hasta 20 caracteres")
        String identificacion,

        @Schema(description = "Nombres y apellidos, o razón social", example = "Ana Prueba Ejemplo")
        @NotBlank(message = "Los nombres o la razón social son obligatorios")
        @Size(max = 200, message = "Los nombres o la razón social admiten hasta 200 caracteres")
        String nombresRazonSocial,

        @Schema(description = "Nacionalidad", example = "Ecuatoriana")
        @NotBlank(message = "La nacionalidad es obligatoria")
        @Size(max = 60, message = "La nacionalidad admite hasta 60 caracteres")
        String nacionalidad,

        @Schema(description = "Teléfono", example = "0990000000")
        @NotBlank(message = "El teléfono es obligatorio")
        @Size(max = 20, message = "El teléfono admite hasta 20 caracteres")
        String telefono,

        @Schema(description = "Correo electrónico", example = "ana.prueba@example.com")
        @NotBlank(message = "El correo es obligatorio")
        @Email(message = "El correo no tiene un formato válido")
        @Size(max = 150, message = "El correo admite hasta 150 caracteres")
        String correo,

        @Schema(description = "Dirección", example = "Calle Ficticia 123, Cuenca")
        @NotBlank(message = "La dirección es obligatoria")
        @Size(max = 250, message = "La dirección admite hasta 250 caracteres")
        String direccion,

        @Schema(description = "Consentimiento para el tratamiento de datos personales; debe ser true",
                example = "true")
        @NotNull(message = "El consentimiento es obligatorio")
        @AssertTrue(message = "El cliente debe aceptar el tratamiento de sus datos personales")
        Boolean consentimiento) {

    /** Sin datos personales (RNF-07). */
    @Override
    public String toString() {
        return "ClienteRequest{tipoIdentificacion=" + tipoIdentificacion + "}";
    }
}
