package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Solicitud sobre datos personales")
public record SolicitudDatosResponse(
        @Schema(example = "c0a1e7d4-2b95-4f38-8d6a-3f1b2c4d5e6f") UUID id,
        @Schema(example = "5d2f8b10-6c3e-4a7d-9b41-0e8c7a6f5d21") UUID clienteId,
        @Schema(example = "RECTIFICACION") String tipo,
        @Schema(description = "Fecha de registro", example = "2026-12-28") LocalDate fecha,
        @Schema(description = "PENDIENTE o ATENDIDA", example = "PENDIENTE") String estado) {
}
