package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Correo de confirmación de una reserva, sin el destinatario ni el contenido")
public record NotificacionCorreoResponse(
        @Schema(example = "9b2f6d10-4c7e-4a35-8f12-d3e4f5a6b7c8") UUID id,
        @Schema(example = "0c9d8e7f-6a5b-4c3d-8e2f-1a0b9c8d7e6f") UUID reservaId,
        @Schema(description = "PENDIENTE, ENVIADA (el servidor de correo la aceptó), ERROR o DESCARTADA (la reserva "
                + "se canceló o fue No-show antes del envío)", example = "ENVIADA") String estado,
        @Schema(description = "Intentos de envío; el reenvío manual los reinicia", example = "1") int intentos,
        @Schema(description = "Nulo mientras no se haya enviado", example = "2026-12-28T11:30:00-05:00",
                nullable = true) OffsetDateTime fechaEnvio) {
}
