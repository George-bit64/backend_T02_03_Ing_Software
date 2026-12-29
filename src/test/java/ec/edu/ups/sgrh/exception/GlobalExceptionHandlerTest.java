package ec.edu.ups.sgrh.exception;

import ec.edu.ups.sgrh.response.ErrorRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.assertj.core.api.AbstractListAssert;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private static ErrorRest unicoError(ResponseEntity<ResponseRest<Object>> r) {
        assertTrue(r.getBody().getData().isEmpty());
        assertEquals(1, r.getBody().getErrors().size());
        return r.getBody().getErrors().getFirst();
    }

    @Test
    void exclusionSinSolapeEsHabitacionNoDisponible() {
        SQLException sql = new SQLException(
                "ERROR: conflicting key value violates exclusion constraint \"ex_sin_solape\"", "23P01");
        var r = handler.manejarIntegridad(new DataIntegrityViolationException("x", sql));
        assertEquals(409, r.getStatusCode().value());
        assertEquals(MensajesError.HABITACION_NO_DISPONIBLE, unicoError(r).getMensaje());
    }

    @Test
    void otraExclusionEsRegistroSuperpuesto() {
        SQLException sql = new SQLException("exclusion constraint \"ex_tarifa\"", "23P01");
        var r = handler.manejarIntegridad(new DataIntegrityViolationException("x", sql));
        assertEquals(409, r.getStatusCode().value());
        assertEquals(MensajesError.REGISTRO_SUPERPUESTO, unicoError(r).getMensaje());
    }

    @Test
    void duplicadoNoExponeNombreDeRestriccion() {
        SQLException sql = new SQLException("duplicate key value violates unique constraint \"uk_cliente\"", "23505");
        var r = handler.manejarIntegridad(new DataIntegrityViolationException("x", sql));
        assertEquals(409, r.getStatusCode().value());
        ErrorRest e = unicoError(r);
        assertEquals(MensajesError.REGISTRO_EN_CONFLICTO, e.getMensaje());
        assertFalse(e.getMensaje().contains("uk_cliente"));
    }

    @Test
    void comprobanteRepetidoIndicaElCampo() {
        SQLException sql = new SQLException("unique constraint \"uk_gasto_comprobante\"", "23505");
        ErrorRest e = unicoError(handler.manejarIntegridad(new DataIntegrityViolationException("x", sql)));
        assertEquals(MensajesError.COMPROBANTE_REPETIDO, e.getMensaje());
        assertEquals("numeroComprobante", e.getCampo());
    }

    @Test
    void interbloqueoEsConflicto() {
        var r = handler.manejarBloqueo(new CannotAcquireLockException("detalle interno",
                new SQLException("deadlock detected", "40P01")));
        assertEquals(409, r.getStatusCode().value());
        assertEquals(MensajesError.OPERACION_SIMULTANEA, r.getBody().getErrors().getFirst().getMensaje());
    }

    @Test
    void excepcionesDeNegocioUsanSuCodigo() {
        assertEquals(404, handler.manejarNoEncontrado(new RecursoNoEncontradoException("No existe"))
                .getStatusCode().value());
        var conflicto = handler.manejarConflicto(new ConflictoException("Duplicado", "identificacion"));
        assertEquals(409, conflicto.getStatusCode().value());
        assertEquals("identificacion", unicoError(conflicto).getCampo());
        var regla = handler.manejarReglaNegocio(new ReglaNegocioException("RN-03 incumplida"));
        assertEquals(422, regla.getStatusCode().value());
        assertEquals(422, unicoError(regla).getCodigo());
    }

    @Test
    void errorNoControladoDevuelveMensajeGenerico() {
        var r = handler.manejarGeneral(new IllegalStateException("detalle interno SELECT * FROM x"));
        assertEquals(500, r.getStatusCode().value());
        ErrorRest e = unicoError(r);
        assertEquals(MensajesError.ERROR_INTERNO, e.getMensaje());
        assertFalse(e.getMensaje().contains("SELECT"));
    }

    @Test
    void errorResponseConservaCodigoYNoExponeDetalle() {
        var r = handler.manejarErrorResponse(new HttpMediaTypeNotAcceptableException(List.of()));
        assertEquals(406, r.getStatusCode().value());
        ErrorRest e = unicoError(r);
        assertEquals(406, e.getCodigo());
        assertEquals(MensajesError.FORMATO_NO_ACEPTABLE, e.getMensaje());

        var conflicto = handler.manejarErrorResponse(
                new ResponseStatusException(HttpStatus.CONFLICT, "constraint uk_interna"));
        assertEquals(409, conflicto.getStatusCode().value());
        assertFalse(unicoError(conflicto).getMensaje().contains("uk_interna"));
    }

    // ---------- 400 ----------

    private record Interno(@NotBlank(message = "El nombre es obligatorio") String nombre) {
    }

    private record Datos(@NotNull(message = "La fecha es obligatoria") String fecha, @Valid Interno interno) {
    }

    /** Solo sirve para tener un parámetro de método con el que construir las excepciones de Spring. */
    @SuppressWarnings("unused")
    private void ejemplo(Datos datos) {
    }

    private static MethodParameter parametro() throws NoSuchMethodException {
        return new MethodParameter(GlobalExceptionHandlerTest.class.getDeclaredMethod("ejemplo", Datos.class), 0);
    }

    /** Código, mensaje y campo de cada error; además comprueba el estado HTTP y que no haya datos. */
    private static AbstractListAssert<?, ?, Tuple, ?> errores(int estado, ResponseEntity<ResponseRest<Object>> r) {
        assertThat(r.getStatusCode().value()).isEqualTo(estado);
        assertThat(r.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(r.getBody().getData()).isEmpty();
        return assertThat(r.getBody().getErrors())
                .extracting(ErrorRest::getCodigo, ErrorRest::getMensaje, ErrorRest::getCampo);
    }

    @Test
    void validacionDevuelveUnErrorPorCampoYLosGlobalesSinCampo() throws Exception {
        BeanPropertyBindingResult resultado = new BeanPropertyBindingResult(new Object(), "datos");
        resultado.addError(new FieldError("datos", "fecha", "La fecha es obligatoria"));
        resultado.addError(new ObjectError("datos", "Los datos no coinciden"));
        errores(400, handler.manejarValidacion(new MethodArgumentNotValidException(parametro(), resultado)))
                .containsExactly(tuple(400, "La fecha es obligatoria", "fecha"),
                        tuple(400, "Los datos no coinciden", null));
    }

    @Test
    void validacionDeParametrosUsaElNombreDelParametroODelCampo() {
        MethodParameter parametro = mock(MethodParameter.class);
        when(parametro.getParameterName()).thenReturn("size");
        ParameterValidationResult resultado = mock(ParameterValidationResult.class);
        when(resultado.getMethodParameter()).thenReturn(parametro);
        when(resultado.getResolvableErrors()).thenReturn(List.of(
                new DefaultMessageSourceResolvable(null, "Máximo 100"),
                new FieldError("datos", "fecha", "La fecha es obligatoria")));
        HandlerMethodValidationException ex = mock(HandlerMethodValidationException.class);
        when(ex.getParameterValidationResults()).thenReturn(List.of(resultado));
        errores(400, handler.manejarValidacionMetodo(ex)).containsExactly(tuple(400, "Máximo 100", "size"),
                tuple(400, "La fecha es obligatoria", "fecha"));

        when(ex.getParameterValidationResults()).thenReturn(List.of());
        errores(400, handler.manejarValidacionMetodo(ex))
                .containsExactly(tuple(400, MensajesError.VALOR_INVALIDO, null));
    }

    /** El campo es el último tramo de la ruta: "nombre", y no "interno.nombre". */
    @Test
    void restriccionesDeBeanValidationIndicanSuCampo() {
        try (ValidatorFactory fabrica = Validation.buildDefaultValidatorFactory()) {
            var violaciones = fabrica.getValidator().validate(new Datos(null, new Interno(" ")));
            errores(400, handler.manejarRestriccion(new ConstraintViolationException(violaciones)))
                    .containsExactlyInAnyOrder(tuple(400, "La fecha es obligatoria", "fecha"),
                            tuple(400, "El nombre es obligatorio", "nombre"));
        }
    }

    @Test
    void parametroFaltanteOConTipoInvalidoIndicaCual() throws Exception {
        errores(400, handler.manejarTipoInvalido(new MethodArgumentTypeMismatchException("abc", UUID.class, "id",
                parametro(), new IllegalArgumentException("Invalid UUID string: abc"))))
                .containsExactly(tuple(400, MensajesError.VALOR_INVALIDO, "id"));
        errores(400, handler.manejarParametroFaltante(
                new MissingServletRequestParameterException("desde", "LocalDate")))
                .containsExactly(tuple(400, MensajesError.PARAMETRO_OBLIGATORIO, "desde"));
        errores(400, handler.manejarGeneral(new MissingRequestHeaderException("X-Prueba", parametro())))
                .containsExactly(tuple(400, MensajesError.CABECERA_OBLIGATORIA, "X-Prueba"));
    }

    // ---------- 401, 403, 405, 415 y demás códigos ----------

    /** RF-02: el mensaje es exacto y no dice si falló el usuario, la clave o el permiso. */
    @Test
    void autenticacionYPermisosUsanElMensajeExacto() {
        errores(401, handler.manejarAccesoNoAutorizado(new AccesoNoAutorizadoException()))
                .containsExactly(tuple(401, "Acceso no autorizado", null));
        errores(401, handler.manejarNoAutenticado(new BadCredentialsException("Bad credentials")))
                .containsExactly(tuple(401, "Acceso no autorizado", null));
        errores(403, handler.manejarAccesoDenegado(new AccessDeniedException("Access Denied")))
                .containsExactly(tuple(403, "Acceso no autorizado", null));
    }

    @Test
    void metodoYTipoDeContenidoNoAdmitidos() {
        errores(405, handler.manejarMetodo(new HttpRequestMethodNotSupportedException("DELETE")))
                .containsExactly(tuple(405, MensajesError.METODO_NO_PERMITIDO, null));
        errores(415, handler.manejarTipoContenido(new HttpMediaTypeNotSupportedException("text/plain")))
                .containsExactly(tuple(415, MensajesError.TIPO_CONTENIDO_NO_SOPORTADO, null));
    }

    /** Las excepciones de Spring sin manejador propio llegan por el manejador general y conservan su código. */
    @ParameterizedTest
    @CsvSource({
            "400, La solicitud no es válida",
            "404, Recurso no encontrado",
            "405, Método HTTP no permitido para este recurso",
            "413, El contenido excede el tamaño permitido",
            "415, Tipo de contenido no soportado",
            "429, La solicitud no es válida",
            "503, Ocurrió un error interno. Intente nuevamente más tarde"
    })
    void cadaCodigoTieneSuMensajeYNoExponeElMotivo(int estado, String mensaje) {
        var ex = new ResponseStatusException(HttpStatus.valueOf(estado), "detalle interno");
        errores(estado, handler.manejarGeneral(ex))
                .containsExactly(tuple(estado, mensaje, null));
    }

    // ---------- Integridad ----------

    /** Hibernate ya trae el nombre de la restricción: no depende del texto del controlador de PostgreSQL. */
    @Test
    void laRestriccionSeReconocePorElNombreQueDaHibernate() {
        SQLException sql = new SQLException("mensaje traducido", "23P01");
        var hibernate = new org.hibernate.exception.ConstraintViolationException("x", sql, "EX_SIN_SOLAPE");
        errores(409, handler.manejarIntegridad(new DataIntegrityViolationException("x", hibernate)))
                .containsExactly(tuple(409, "Habitación no disponible", null));
    }

    @Test
    void sinDatosDeLaRestriccionElMensajeEsGenerico() {
        for (Throwable causa : new Throwable[]{null, new IllegalStateException("x"), new SQLException()}) {
            errores(409, handler.manejarIntegridad(new DataIntegrityViolationException("insert into x", causa)))
                    .containsExactly(tuple(409, MensajesError.REGISTRO_EN_CONFLICTO, null));
        }
    }
}
