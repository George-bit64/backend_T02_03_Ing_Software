package ec.edu.ups.sgrh.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Opciones del check-out (RF-18)")
public record CheckOutRequest(
        @Schema(description = "Con true permite la salida con saldo pendiente; solo Administrador o Gerente. "
                + "Por defecto, false", example = "false", nullable = true)
        Boolean autorizarSaldo) {
}
