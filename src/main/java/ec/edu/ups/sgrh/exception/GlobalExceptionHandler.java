package ec.edu.ups.sgrh.exception;

import ec.edu.ups.sgrh.response.ErrorRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Traduce toda excepción a una respuesta {@link ResponseRest} con el código HTTP de la sección 2
 * de CLAUDE.md. Nunca devuelve trazas, SQL ni nombres de restricciones: el detalle de los
 * errores 500 solo va al log. Siempre responde en JSON, aunque la petición solo acepte otro formato,
 * como PDF al exportar un reporte.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** SQLSTATE de PostgreSQL para una violación de restricción de exclusión. */
    static final String SQLSTATE_EXCLUSION = "23P01";
    /** Restricción que impide la sobre-reserva (RF-12, DA-01). */
    static final String RESTRICCION_SIN_SOLAPE = "ex_sin_solape";
    /** Índice que impide registrar dos veces el comprobante de un proveedor (RF-24). */
    static final String INDICE_COMPROBANTE = "uk_gasto_comprobante";

    // ---------- 400: formato y Bean Validation ----------

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ResponseRest<Object>> manejarValidacion(MethodArgumentNotValidException ex) {
        List<ErrorRest> errores = new ArrayList<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            errores.add(new ErrorRest(400, fe.getDefaultMessage(), fe.getField()));
        }
        for (ObjectError oe : ex.getBindingResult().getGlobalErrors()) {
            errores.add(new ErrorRest(400, oe.getDefaultMessage(), null));
        }
        return responder(HttpStatus.BAD_REQUEST, errores);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ResponseRest<Object>> manejarValidacionMetodo(HandlerMethodValidationException ex) {
        List<ErrorRest> errores = new ArrayList<>();
        ex.getParameterValidationResults().forEach(resultado -> {
            String campo = resultado.getMethodParameter().getParameterName();
            for (MessageSourceResolvable error : resultado.getResolvableErrors()) {
                String nombre = error instanceof FieldError fe ? fe.getField() : campo;
                errores.add(new ErrorRest(400, error.getDefaultMessage(), nombre));
            }
        });
        if (errores.isEmpty()) {
            errores.add(new ErrorRest(400, MensajesError.VALOR_INVALIDO, null));
        }
        return responder(HttpStatus.BAD_REQUEST, errores);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ResponseRest<Object>> manejarRestriccion(ConstraintViolationException ex) {
        List<ErrorRest> errores = new ArrayList<>();
        for (ConstraintViolation<?> v : ex.getConstraintViolations()) {
            errores.add(new ErrorRest(400, v.getMessage(), ultimoNodo(v.getPropertyPath())));
        }
        return responder(HttpStatus.BAD_REQUEST, errores);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ResponseRest<Object>> manejarCuerpoIlegible(HttpMessageNotReadableException ex) {
        return responder(HttpStatus.BAD_REQUEST, new ErrorRest(400, MensajesError.CUERPO_INVALIDO));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ResponseRest<Object>> manejarTipoInvalido(MethodArgumentTypeMismatchException ex) {
        return responder(HttpStatus.BAD_REQUEST,
                new ErrorRest(400, MensajesError.VALOR_INVALIDO, ex.getName()));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ResponseRest<Object>> manejarParametroFaltante(MissingServletRequestParameterException ex) {
        return responder(HttpStatus.BAD_REQUEST,
                new ErrorRest(400, MensajesError.PARAMETRO_OBLIGATORIO, ex.getParameterName()));
    }

    // ---------- 401 / 403 lanzados dentro del controller (seguridad por método) ----------

    @ExceptionHandler(AccesoNoAutorizadoException.class)
    public ResponseEntity<ResponseRest<Object>> manejarAccesoNoAutorizado(AccesoNoAutorizadoException ex) {
        return responder(HttpStatus.UNAUTHORIZED, new ErrorRest(401, MensajesError.ACCESO_NO_AUTORIZADO));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ResponseRest<Object>> manejarNoAutenticado(AuthenticationException ex) {
        return responder(HttpStatus.UNAUTHORIZED, new ErrorRest(401, MensajesError.ACCESO_NO_AUTORIZADO));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ResponseRest<Object>> manejarAccesoDenegado(AccessDeniedException ex) {
        return responder(HttpStatus.FORBIDDEN, new ErrorRest(403, MensajesError.ACCESO_NO_AUTORIZADO));
    }

    // ---------- 404, 405, 415 ----------

    @ExceptionHandler(RecursoNoEncontradoException.class)
    public ResponseEntity<ResponseRest<Object>> manejarNoEncontrado(RecursoNoEncontradoException ex) {
        return responder(HttpStatus.NOT_FOUND, new ErrorRest(404, ex.getMessage()));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ResponseRest<Object>> manejarRutaInexistente(NoResourceFoundException ex) {
        return responder(HttpStatus.NOT_FOUND, new ErrorRest(404, MensajesError.RECURSO_NO_ENCONTRADO));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ResponseRest<Object>> manejarMetodo(HttpRequestMethodNotSupportedException ex) {
        return responder(HttpStatus.METHOD_NOT_ALLOWED, new ErrorRest(405, MensajesError.METODO_NO_PERMITIDO));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ResponseRest<Object>> manejarTipoContenido(HttpMediaTypeNotSupportedException ex) {
        return responder(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                new ErrorRest(415, MensajesError.TIPO_CONTENIDO_NO_SOPORTADO));
    }

    // ---------- 409 y 422: negocio ----------

    @ExceptionHandler(ConflictoException.class)
    public ResponseEntity<ResponseRest<Object>> manejarConflicto(ConflictoException ex) {
        return responder(HttpStatus.CONFLICT, new ErrorRest(409, ex.getMessage(), ex.getCampo()));
    }

    @ExceptionHandler(ReglaNegocioException.class)
    public ResponseEntity<ResponseRest<Object>> manejarReglaNegocio(ReglaNegocioException ex) {
        return responder(HttpStatus.UNPROCESSABLE_CONTENT, new ErrorRest(422, ex.getMessage(), ex.getCampo()));
    }

    /**
     * Violaciones de integridad de PostgreSQL. SQLSTATE 23P01 en {@code ex_sin_solape} es la
     * garantía contra la sobre-reserva (RF-12) y se informa como "Habitación no disponible". Un
     * choque en {@code uk_gasto_comprobante} es un comprobante registrado a la vez dos veces (RF-24).
     * El nombre de la restricción solo se usa aquí; nunca se devuelve al cliente.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ResponseRest<Object>> manejarIntegridad(DataIntegrityViolationException ex) {
        String restriccion = Objects.requireNonNullElse(nombreRestriccion(ex), "").toLowerCase();
        String mensaje = MensajesError.REGISTRO_EN_CONFLICTO;
        String campo = null;
        if (SQLSTATE_EXCLUSION.equals(sqlState(ex))) {
            mensaje = restriccion.contains(RESTRICCION_SIN_SOLAPE)
                    ? MensajesError.HABITACION_NO_DISPONIBLE
                    : MensajesError.REGISTRO_SUPERPUESTO;
        } else if (restriccion.contains(INDICE_COMPROBANTE)) {
            mensaje = MensajesError.COMPROBANTE_REPETIDO;
            campo = "numeroComprobante";
        }
        LOG.warn("Violación de integridad de datos (SQLSTATE {})", sqlState(ex));
        return responder(HttpStatus.CONFLICT, new ErrorRest(409, mensaje, campo));
    }

    /**
     * Interbloqueo o bloqueo no obtenido. PostgreSQL puede resolver así dos altas simultáneas que
     * chocan en una restricción de exclusión: cancela una con 40P01 en lugar de 23P01.
     */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ResponseRest<Object>> manejarBloqueo(PessimisticLockingFailureException ex) {
        LOG.warn("Operaciones simultáneas en conflicto (SQLSTATE {})", sqlState(ex));
        return responder(HttpStatus.CONFLICT, new ErrorRest(409, MensajesError.OPERACION_SIMULTANEA));
    }

    // ---------- Otras excepciones HTTP de Spring (ErrorResponse) ----------

    /**
     * Excepciones de Spring que ya traen su código HTTP y no tienen manejador propio:
     * cabecera o variable de ruta faltante, 406, 413, {@code ResponseStatusException}, etc.
     * Conserva el código original y responde con un mensaje en español, sin exponer el
     * detalle interno (ni siquiera el {@code reason} de un {@code ResponseStatusException}).
     * <p>
     * {@code @ExceptionHandler(ErrorResponse.class)} no compila porque {@code ErrorResponse} es una
     * interfaz y la anotación solo admite subtipos de {@code Throwable}; por eso
     * {@link #manejarGeneral(Exception)} delega aquí. Los manejadores específicos (400, 404, 405,
     * 415) tienen prioridad porque Spring elige siempre la excepción más concreta.
     */
    public ResponseEntity<ResponseRest<Object>> manejarErrorResponse(ErrorResponse ex) {
        HttpStatusCode estado = ex.getStatusCode();
        String campo = ex instanceof MissingRequestHeaderException mh ? mh.getHeaderName() : null;
        LOG.warn("Solicitud rechazada con HTTP {}: {}", estado.value(), ex.getClass().getSimpleName());
        ResponseRest<Object> respuesta = new ResponseRest<>();
        respuesta.agregarError(new ErrorRest(estado.value(), mensajePara(ex, estado), campo));
        return ResponseEntity.status(estado).contentType(MediaType.APPLICATION_JSON).body(respuesta);
    }

    private static String mensajePara(ErrorResponse ex, HttpStatusCode estado) {
        if (ex instanceof MissingRequestHeaderException) {
            return MensajesError.CABECERA_OBLIGATORIA;
        }
        return switch (estado.value()) {
            case 400 -> MensajesError.SOLICITUD_INVALIDA;
            case 404 -> MensajesError.RECURSO_NO_ENCONTRADO;
            case 405 -> MensajesError.METODO_NO_PERMITIDO;
            case 406 -> MensajesError.FORMATO_NO_ACEPTABLE;
            case 409 -> MensajesError.REGISTRO_EN_CONFLICTO;
            case 413 -> MensajesError.CONTENIDO_DEMASIADO_GRANDE;
            case 415 -> MensajesError.TIPO_CONTENIDO_NO_SOPORTADO;
            default -> estado.is4xxClientError() ? MensajesError.SOLICITUD_INVALIDA : MensajesError.ERROR_INTERNO;
        };
    }

    // ---------- 500 ----------

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ResponseRest<Object>> manejarGeneral(Exception ex) {
        if (ex instanceof ErrorResponse errorResponse) {
            return manejarErrorResponse(errorResponse);
        }
        LOG.error("Error no controlado: {}", ex.getClass().getName(), ex);
        return responder(HttpStatus.INTERNAL_SERVER_ERROR, new ErrorRest(500, MensajesError.ERROR_INTERNO));
    }

    // ---------- utilidades ----------

    private static ResponseEntity<ResponseRest<Object>> responder(HttpStatus estado, ErrorRest error) {
        return responder(estado, List.of(error));
    }

    private static ResponseEntity<ResponseRest<Object>> responder(HttpStatus estado, List<ErrorRest> errores) {
        ResponseRest<Object> respuesta = new ResponseRest<>();
        respuesta.setErrors(errores);
        return ResponseEntity.status(estado).contentType(MediaType.APPLICATION_JSON).body(respuesta);
    }

    private static String ultimoNodo(Path ruta) {
        String nombre = null;
        for (Path.Node nodo : ruta) {
            nombre = nodo.getName();
        }
        return nombre;
    }

    static String sqlState(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return null;
    }

    static String nombreRestriccion(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof org.hibernate.exception.ConstraintViolationException cv
                    && cv.getConstraintName() != null) {
                return cv.getConstraintName();
            }
            if (t.getCause() == t) {
                break;
            }
        }
        // Respaldo: el mensaje del driver de PostgreSQL incluye el nombre de la restricción.
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && sql.getMessage() != null) {
                return sql.getMessage();
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return null;
    }
}
