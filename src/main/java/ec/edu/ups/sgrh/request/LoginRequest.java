package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Credenciales de inicio de sesión")
public record LoginRequest(
        @Schema(description = "Nombre de usuario", example = "admin")
        @NotBlank(message = "El usuario es obligatorio")
        @Size(max = 50, message = "El usuario admite hasta 50 caracteres")
        String usuario,

        @Schema(description = "Contraseña", example = "ClaveSegura2026", format = "password")
        @NotBlank(message = "La contraseña es obligatoria")
        @Size(max = 72, message = "La contraseña admite hasta 72 caracteres")
        String clave) {

    @Override
    public String toString() {
        return "LoginRequest{usuario=[REDACTADO], clave=[REDACTADO]}";
    }
}
