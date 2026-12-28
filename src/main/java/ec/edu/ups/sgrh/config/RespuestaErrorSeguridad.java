package ec.edu.ups.sgrh.config;

import ec.edu.ups.sgrh.exception.MensajesError;
import ec.edu.ups.sgrh.response.ErrorRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Escribe un {@link ResponseRest} con el mensaje "Acceso no autorizado" (RF-02) para los
 * errores 401 y 403 que Spring Security produce antes de llegar al controller.
 */
final class RespuestaErrorSeguridad {

    private RespuestaErrorSeguridad() {
    }

    static void escribir(HttpServletResponse response, JsonMapper jsonMapper, int estado) throws IOException {
        escribir(response, jsonMapper, estado, MensajesError.ACCESO_NO_AUTORIZADO);
    }

    static void escribir(HttpServletResponse response, JsonMapper jsonMapper, int estado, String mensaje)
            throws IOException {
        ResponseRest<Object> cuerpo = new ResponseRest<>();
        cuerpo.agregarError(new ErrorRest(estado, mensaje));
        response.setStatus(estado);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        jsonMapper.writeValue(response.getOutputStream(), cuerpo);
    }
}
