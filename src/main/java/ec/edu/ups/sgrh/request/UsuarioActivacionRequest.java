package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Activa o desactiva un usuario (RF-01)")
public record UsuarioActivacionRequest(
        @Schema(description = "true para activar, false para desactivar", example = "false")
        @NotNull(message = "El estado activo es obligatorio")
        Boolean activo) {
}
