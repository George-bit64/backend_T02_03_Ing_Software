package ec.edu.ups.sgrh.integration;

/**
 * Respuesta del SRI a un comprobante.
 *
 * @param numeroAutorizacion solo si lo autorizó
 * @param motivo             solo si lo rechazó
 */
public record RespuestaSRI(Resultado resultado, String numeroAutorizacion, String motivo) {

    public enum Resultado {
        AUTORIZADA,
        RECHAZADA,
        SIN_RESPUESTA
    }

    public static RespuestaSRI autorizada(String numeroAutorizacion) {
        return new RespuestaSRI(Resultado.AUTORIZADA, numeroAutorizacion, null);
    }

    public static RespuestaSRI rechazada(String motivo) {
        return new RespuestaSRI(Resultado.RECHAZADA, null, motivo);
    }

    public static RespuestaSRI sinRespuesta() {
        return new RespuestaSRI(Resultado.SIN_RESPUESTA, null, null);
    }
}
