package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Usuario del sistema (sin la contraseña)")
public record UsuarioResponse(
        @Schema(example = "3f1c2a8e-5b7d-4c1e-9a2b-1d2e3f4a5b6c") UUID id,
        @Schema(example = "María Fernanda López") String nombres,
        @Schema(example = "0102030405") String cedula,
        @Schema(example = "mlopez@hotel.ec") String correo,
        @Schema(example = "mlopez") String usuario,
        @Schema(example = "RECEPCIONISTA") String perfil,
        @Schema(example = "true") boolean activo,
        @Schema(description = "Intentos fallidos consecutivos", example = "0") int intentosFallidos,
        @Schema(description = "Cuenta bloqueada tras 5 intentos fallidos (RNF-04)", example = "false") boolean bloqueado) {
}
