package ec.edu.ups.sgrh.request;

import ec.edu.ups.sgrh.model.Perfil;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos para editar un usuario (RF-01). La contraseña es opcional: si se envía, se reemplaza.")
public record UsuarioActualizarRequest(
        @Schema(description = "Nombres completos", example = "María Fernanda López")
        @NotBlank(message = "Los nombres son obligatorios")
        @Size(max = 150, message = "Los nombres admiten hasta 150 caracteres")
        String nombres,

        @Schema(description = "Cédula de 10 dígitos", example = "0102030405")
        @NotBlank(message = "La cédula es obligatoria")
        @Pattern(regexp = "\\d{10}", message = "La cédula debe tener 10 dígitos")
        String cedula,

        @Schema(description = "Correo electrónico", example = "mlopez@hotel.ec")
        @NotBlank(message = "El correo es obligatorio")
        @Email(message = "El correo no tiene un formato válido")
        @Size(max = 150, message = "El correo admite hasta 150 caracteres")
        String correo,

        @Schema(description = "Nombre de usuario para iniciar sesión", example = "mlopez")
        @NotBlank(message = "El usuario es obligatorio")
        @Size(max = 50, message = "El usuario admite hasta 50 caracteres")
        String usuario,

        @Schema(description = "Nueva contraseña de 8 a 72 caracteres; omitir para conservar la actual",
                example = "NuevaClave2026", format = "password", nullable = true)
        @Size(min = 8, max = 72, message = "La contraseña debe tener entre 8 y 72 caracteres")
        String clave,

        @Schema(description = "Perfil de acceso", example = "GERENTE")
        @NotNull(message = "El perfil es obligatorio")
        Perfil perfil) {

    @Override
    public String toString() {
        return "UsuarioActualizarRequest{perfil=" + perfil + "}";
    }
}
