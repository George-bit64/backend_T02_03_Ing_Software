package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "A nombre de quién se emite la factura (RF-19). Sin datos, al cliente de la reserva")
public record FacturaRequest(
        @Schema(description = "Otro cliente registrado, por ejemplo una empresa; no se combina con consumidorFinal",
                example = "7d1f0c3a-2b4e-4f60-8a91-b2c3d4e5f607", nullable = true)
        UUID clienteId,

        @Schema(description = "Con true se emite a consumidor final, si el total no supera el máximo permitido "
                + "(RN-06). Por defecto, false", example = "false", nullable = true)
        Boolean consumidorFinal) {
}
