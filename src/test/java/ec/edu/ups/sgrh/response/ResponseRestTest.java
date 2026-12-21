package ec.edu.ups.sgrh.response;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResponseRestTest {

    @Test
    void nuevaRespuestaTieneListasVacias() {
        ResponseRest<String> r = new ResponseRest<>();
        assertNotNull(r.getData());
        assertNotNull(r.getErrors());
        assertTrue(r.getData().isEmpty());
        assertTrue(r.getErrors().isEmpty());
    }

    @Test
    void asignarNuloDejaListaVacia() {
        ResponseRest<String> r = new ResponseRest<>();
        r.setData(null);
        r.setErrors(null);
        assertTrue(r.getData().isEmpty());
        assertTrue(r.getErrors().isEmpty());
    }

    @Test
    void agregaDatosYErrores() {
        ResponseRest<String> r = new ResponseRest<>();
        r.agregarDato("a");
        r.agregarError(new ErrorRest(409, "Conflicto"));
        assertEquals(1, r.getData().size());
        assertEquals(409, r.getErrors().getFirst().getCodigo());
        assertNull(r.getErrors().getFirst().getCampo());
    }
}
