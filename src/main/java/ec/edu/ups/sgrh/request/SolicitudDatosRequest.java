package ec.edu.ups.sgrh.request;

import ec.edu.ups.sgrh.model.TipoSolicitud;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Solicitud del cliente sobre sus datos personales (RF-08)")
public record SolicitudDatosRequest(
        @Schema(description = "Tipo de solicitud", example = "RECTIFICACION")
        @NotNull(message = "El tipo de solicitud es obligatorio")
        TipoSolicitud tipo) {
}
