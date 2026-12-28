package ec.edu.ups.sgrh.exception;

import ec.edu.ups.sgrh.response.ErrorRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.server.ResponseStatusException;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
