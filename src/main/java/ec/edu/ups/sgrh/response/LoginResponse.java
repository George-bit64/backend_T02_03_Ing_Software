package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Token de acceso emitido al iniciar sesión")
public record LoginResponse(
        @Schema(description = "JWT firmado con HS256", example = "eyJhbGciOiJIUzI1NiJ9...")
        String token,
        @Schema(description = "Tipo de token", example = "Bearer")
        String tipo,
        @Schema(description = "Fecha y hora de expiración (ISO-8601, 8 horas)", example = "2026-12-22T03:00:00Z")
        Instant expiraEn,
        @Schema(description = "Nombre de usuario", example = "admin")
        String usuario,
        @Schema(description = "Perfil del usuario", example = "ADMINISTRADOR")
        String perfil) {
}
