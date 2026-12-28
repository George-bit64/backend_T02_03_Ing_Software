package ec.edu.ups.sgrh.config;

import ec.edu.ups.sgrh.exception.MensajesError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

/**
 * Responde 401 con {@code ResponseRest} cuando la petición no está autenticada, o 500 si la base de
 * datos no permitió comprobarlo.
 */
@Component
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private static final Logger LOG = LoggerFactory.getLogger(RestAuthenticationEntryPoint.class);

    private final JsonMapper jsonMapper;

    public RestAuthenticationEntryPoint(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        if (authException instanceof UsuarioNoVerificableException) {
            LOG.error("No se pudo comprobar el usuario del token", authException);
            RespuestaErrorSeguridad.escribir(response, jsonMapper, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    MensajesError.ERROR_INTERNO);
            return;
        }
        RespuestaErrorSeguridad.escribir(response, jsonMapper, HttpServletResponse.SC_UNAUTHORIZED);
    }
}
