package ec.edu.ups.sgrh.integration;

import ec.edu.ups.sgrh.integration.PasarelaSRISimulada.Modo;
import ec.edu.ups.sgrh.integration.RespuestaSRI.Resultado;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasarelaSRISimuladaTest {

    @Test
    void autorizaConUnNumeroQueSeDeclaraSimuladoYNoCambiaAlReenviar() {
        PasarelaSRISimulada sri = new PasarelaSRISimulada(Modo.AUTORIZA);
        RespuestaSRI r = sri.enviar("<a/>");
        assertEquals(Resultado.AUTORIZADA, r.resultado());
        assertTrue(r.numeroAutorizacion().matches("SIMULADO-[0-9A-F]{40}"));
        assertEquals(r, sri.enviar("<a/>"));
        assertNotEquals(r, sri.enviar("<b/>"));
    }

    @Test
    void rechazaConMotivoONoResponde() {
        RespuestaSRI rechazo = new PasarelaSRISimulada(Modo.RECHAZA).enviar("<a/>");
        assertEquals(Resultado.RECHAZADA, rechazo.resultado());
        assertTrue(rechazo.motivo().contains("simulado"));
        assertNull(rechazo.numeroAutorizacion());
        assertEquals(RespuestaSRI.sinRespuesta(), new PasarelaSRISimulada(Modo.NO_RESPONDE).enviar("<a/>"));
    }
}
