package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.CuentaContable;
import ec.edu.ups.sgrh.model.TipoCuenta;
import ec.edu.ups.sgrh.repository.CuentaContableRepository;
import ec.edu.ups.sgrh.repository.LineaAsientoRepository;
import ec.edu.ups.sgrh.repository.ReglaContableRepository;
import ec.edu.ups.sgrh.request.CuentaContableActualizarRequest;
import ec.edu.ups.sgrh.request.CuentaContableCrearRequest;
import ec.edu.ups.sgrh.response.CuentaContableResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CuentaContableServiceImplTest {

    private final UUID actor = UUID.randomUUID();

    private CuentaContableRepository repo;
    private ReglaContableRepository reglas;
    private LineaAsientoRepository lineas;
    private RegistroBitacoraService bitacora;
    private CuentaContableServiceImpl service;

    @BeforeEach
    void preparar() {
        repo = mock(CuentaContableRepository.class);
        reglas = mock(ReglaContableRepository.class);
        lineas = mock(LineaAsientoRepository.class);
        bitacora = mock(RegistroBitacoraService.class);
        service = new CuentaContableServiceImpl(repo, reglas, lineas, bitacora);
        when(repo.save(any(CuentaContable.class))).thenAnswer(inv -> inv.getArgument(0));
        // Como la consulta real: devuelve solo las cuentas que existen.
        when(repo.bloquearEnOrden(any())).thenAnswer(inv -> inv.<Collection<String>>getArgument(0).stream()
                .flatMap(codigo -> repo.findById(codigo).stream()).toList());
    }

    private CuentaContable existente(String codigo, CuentaContable padre, boolean esMovimiento) {
        CuentaContable c = new CuentaContable();
        c.setCodigo(codigo);
        c.setCuentaPadre(padre);
        c.setNombre("Cuenta " + codigo);
        c.setTipo(TipoCuenta.ACTIVO);
        c.setEsMovimiento(esMovimiento);
        when(repo.findById(codigo)).thenReturn(Optional.of(c));
        when(repo.existsById(codigo)).thenReturn(true);
        return c;
    }

    private void usadaEnReglas(String codigo) {
        when(reglas.existsByCuentaDebeCodigoOrCuentaHaberCodigo(codigo, codigo)).thenReturn(true);
    }

    private static CuentaContableCrearRequest crearRequest(String codigo, String padre) {
        return new CuentaContableCrearRequest(codigo, padre, " Caja ", TipoCuenta.ACTIVO, true);
    }

    private static CuentaContableActualizarRequest editarRequest(String padre, boolean esMovimiento) {
        return new CuentaContableActualizarRequest(padre, "Bancos", TipoCuenta.ACTIVO, esMovimiento);
    }

    @Test
    void crearGuardaCuentaActivaConPadreYRegistraBitacora() {
        existente("1", null, false);

        CuentaContableResponse r = service.crear(crearRequest("1.1", "1"), actor);

        assertEquals("1.1", r.codigo());
        assertEquals("1", r.cuentaPadreCodigo());
        assertEquals("Caja", r.nombre());
        assertTrue(r.activo());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "CuentaContable", "1.1");
    }

    @Test
    void crearConCodigoDuplicadoEsConflicto() {
        existente("1", null, false);

        ConflictoException ex = assertThrows(ConflictoException.class,
                () -> service.crear(crearRequest("1", null), actor));

        assertEquals("codigo", ex.getCampo());
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void crearConPadreInexistenteIncumpleRegla() {
        ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
                () -> service.crear(crearRequest("9.1", "9"), actor));

        assertEquals("cuentaPadreCodigo", ex.getCampo());
        verify(repo, never()).save(any());
    }

    @Test
    void listarOrdenaSiemprePorCodigoYFiltraRaices() {
        CuentaContable raiz = existente("1", null, false);
        CuentaContable hija = existente("1.1", raiz, true);
        PageRequest esperado = PageRequest.of(2, 5, Sort.by("codigo"));
        PageRequest pedido = PageRequest.of(2, 5, Sort.by("nombre"));
        when(repo.findAll(esperado)).thenReturn(new PageImpl<>(List.of(raiz, hija)));
        when(repo.findByCuentaPadreIsNull(esperado)).thenReturn(new PageImpl<>(List.of(raiz)));
        when(repo.findByCuentaPadreCodigo("1", esperado)).thenReturn(new PageImpl<>(List.of(hija)));

        assertEquals(2, service.listar(false, pedido).size());
        assertEquals("1", service.listar(true, pedido).getFirst().codigo());
        assertEquals("1.1", service.listarSubcuentas("1", pedido).getFirst().codigo());
    }

    @Test
    void cuentaInexistenteNoSeEncuentra() {
        assertThrows(RecursoNoEncontradoException.class, () -> service.obtener("9"));
        assertThrows(RecursoNoEncontradoException.class,
                () -> service.listarSubcuentas("9", PageRequest.of(0, 20)));
        assertThrows(RecursoNoEncontradoException.class,
                () -> service.actualizar("9", editarRequest(null, true), actor));
        assertThrows(RecursoNoEncontradoException.class, () -> service.cambiarActivo("9", false, actor));
        assertThrows(RecursoNoEncontradoException.class, () -> service.eliminar("9", actor));
        verifyNoInteractions(bitacora);
    }

    @Test
    void actualizarCambiaDatosYRegistraBitacora() {
        CuentaContable raiz = existente("1", null, false);
        existente("1.1", raiz, true);

        CuentaContableResponse r = service.actualizar("1.1", editarRequest(null, false), actor);

        assertEquals("Bancos", r.nombre());
        assertNull(r.cuentaPadreCodigo());
        assertFalse(r.esMovimiento());
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "CuentaContable", "1.1");
    }

    @Test
    void actualizarRechazaCiclosEnLaJerarquia() {
        CuentaContable raiz = existente("1", null, false);
        CuentaContable hija = existente("1.1", raiz, false);
        existente("1.1.01", hija, true);

        assertThrows(ReglaNegocioException.class, () -> service.actualizar("1", editarRequest("1", false), actor));
        assertThrows(ReglaNegocioException.class,
                () -> service.actualizar("1", editarRequest("1.1.01", false), actor));
        assertNull(raiz.getCuentaPadre());
        verify(repo, never()).save(any());
    }

    @Test
    void elCodigoDeLaSubcuentaDebeEmpezarPorElDelPadre() {
        existente("1", null, false);
        existente("2", null, false);
        existente("1.1", null, true);

        for (String codigo : List.of("4.1", "11", "10.1")) {
            ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
                    () -> service.crear(crearRequest(codigo, "1"), actor));
            assertEquals("cuentaPadreCodigo", ex.getCampo());
        }
        assertThrows(ReglaNegocioException.class, () -> service.actualizar("1.1", editarRequest("2", true), actor));
        verify(repo, never()).save(any());
        assertEquals("1", service.actualizar("1.1", editarRequest("1", true), actor).cuentaPadreCodigo());
    }

    @Test
    void unaCuentaDeMovimientoNoTieneSubcuentas() {
        existente("1", null, true);
        existente("1.1", null, true);
        CuentaContable grupo = existente("2", null, false);
        when(repo.existsByCuentaPadreCodigo("2")).thenReturn(true);

        assertThrows(ReglaNegocioException.class, () -> service.crear(crearRequest("1.2", "1"), actor));
        assertThrows(ReglaNegocioException.class, () -> service.actualizar("1.1", editarRequest("1", true), actor));
        ConflictoException ex = assertThrows(ConflictoException.class,
                () -> service.actualizar("2", editarRequest(null, true), actor));

        assertEquals("esMovimiento", ex.getCampo());
        assertFalse(grupo.isEsMovimiento());
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void unCicloYaGuardadoNoDejaElRecorridoEnBucle() {
        CuentaContable a = existente("1", null, false);
        CuentaContable b = existente("1.1", a, false);
        a.setCuentaPadre(b);
        existente("1.1.01", null, true);

        CuentaContableResponse r = assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> service.actualizar("1.1.01", editarRequest("1.1", true), actor));

        assertEquals("1.1", r.cuentaPadreCodigo());
    }

    @Test
    void cuentaUsadaEnReglasNoDejaDeSerDeMovimientoNiSeDesactivaNiSeElimina() {
        CuentaContable cuenta = existente("1", null, true);
        usadaEnReglas("1");

        assertThrows(ConflictoException.class, () -> service.actualizar("1", editarRequest(null, false), actor));
        assertThrows(ConflictoException.class, () -> service.cambiarActivo("1", false, actor));
        assertThrows(ConflictoException.class, () -> service.eliminar("1", actor));

        assertTrue(cuenta.isEsMovimiento());
        assertTrue(cuenta.isActivo());
        verify(repo, never()).delete(any());
        verifyNoInteractions(bitacora);
        assertEquals("Bancos", service.actualizar("1", editarRequest(null, true), actor).nombre());
    }

    @Test
    void cambiarActivoRegistraLaAccionCorrespondiente() {
        existente("1", null, true);

        assertFalse(service.cambiarActivo("1", false, actor).activo());
        assertTrue(service.cambiarActivo("1", true, actor).activo());

        verify(bitacora).registrar(actor, AccionBitacora.DESACTIVAR, "CuentaContable", "1");
        verify(bitacora).registrar(actor, AccionBitacora.ACTIVAR, "CuentaContable", "1");
    }

    @Test
    void eliminarConSubcuentasEsConflicto() {
        existente("1", null, false);
        when(repo.existsByCuentaPadreCodigo("1")).thenReturn(true);

        assertThrows(ConflictoException.class, () -> service.eliminar("1", actor));

        verify(repo, never()).delete(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void eliminarCuentaSinUsoRegistraBitacora() {
        CuentaContable cuenta = existente("1", null, true);

        service.eliminar("1", actor);

        verify(repo).delete(cuenta);
        verify(bitacora).registrar(actor, AccionBitacora.ELIMINAR, "CuentaContable", "1");
    }

    @Test
    void conMovimientosNoSeEliminaNiDejaDeSerDeMovimiento() {
        existente("1.1.01", null, true);
        when(lineas.existsByCuentaCodigo("1.1.01")).thenReturn(true);

        assertTrue(assertThrows(ConflictoException.class, () -> service.eliminar("1.1.01", UUID.randomUUID()))
                .getMessage().contains("movimientos"));
        assertTrue(assertThrows(ConflictoException.class,
                () -> service.actualizar("1.1.01", editarRequest(null, false), UUID.randomUUID()))
                .getMessage().contains("movimientos"));
        verify(repo, never()).delete(any());
        verify(repo, never()).save(any());
    }

    @Test
    void conMovimientosNoCambiaDeTipo() {
        existente("1.1.01", null, true).setTipo(TipoCuenta.GASTO);
        when(lineas.existsByCuentaCodigo("1.1.01")).thenReturn(true);
        assertEquals("tipo", assertThrows(ConflictoException.class,
                () -> service.actualizar("1.1.01", editarRequest(null, true), UUID.randomUUID())).getCampo());
        verify(repo, never()).save(any());

        when(lineas.existsByCuentaCodigo("1.1.01")).thenReturn(false);
        assertEquals("ACTIVO", service.actualizar("1.1.01", editarRequest(null, true), UUID.randomUUID()).tipo());
    }

    @Test
    void obtenerYListarDevuelvenTodosLosDatosDeLaCuenta() {
        CuentaContable raiz = existente("1", null, false);
        CuentaContable hija = existente("1.1", raiz, true);
        hija.setActivo(false);
        PageRequest pagina = PageRequest.of(0, 5, Sort.by("codigo"));
        when(repo.findAll(pagina)).thenReturn(new PageImpl<>(List.of(raiz, hija)));
        CuentaContableResponse esperada =
                new CuentaContableResponse("1.1", "1", "Cuenta 1.1", "ACTIVO", true, false);
        assertThat(service.obtener("1.1")).isEqualTo(esperada);
        assertThat(service.listar(false, pagina)).containsExactly(
                new CuentaContableResponse("1", null, "Cuenta 1", "ACTIVO", false, true), esperada);
    }

    /** A-08: se bloquean todas a la vez y antes de validar, para que nada cambie hasta guardar. */
    @Test
    void cadaCambioBloqueaSusCuentasAntesDeValidarYGuardar() {
        existente("1", null, false);
        CuentaContable cuenta = existente("1.1", null, true);
        InOrder orden = inOrder(repo, lineas, reglas);

        service.crear(crearRequest("1.2", "1"), actor);
        orden.verify(repo).bloquearEnOrden(List.of("1"));
        orden.verify(repo).save(any());

        service.actualizar("1.1", editarRequest("1", false), actor);
        orden.verify(repo).bloquearEnOrden(List.of("1.1", "1"));
        orden.verify(lineas).existsByCuentaCodigo("1.1");
        orden.verify(reglas).existsByCuentaDebeCodigoOrCuentaHaberCodigo("1.1", "1.1");
        orden.verify(repo).save(cuenta);

        service.cambiarActivo("1.1", false, actor);
        orden.verify(repo).bloquearEnOrden(List.of("1.1"));
        orden.verify(reglas).existsByCuentaDebeCodigoOrCuentaHaberCodigo("1.1", "1.1");
        orden.verify(repo).save(cuenta);

        service.eliminar("1.1", actor);
        orden.verify(repo).bloquearEnOrden(List.of("1.1"));
        orden.verify(repo).existsByCuentaPadreCodigo("1.1");
        orden.verify(lineas).existsByCuentaCodigo("1.1");
        orden.verify(reglas).existsByCuentaDebeCodigoOrCuentaHaberCodigo("1.1", "1.1");
        orden.verify(repo).delete(cuenta);
    }

    @Test
    void unaCuentaRaizSeCreaSinBloquearNada() {
        assertThat(service.crear(crearRequest("7", null), actor).cuentaPadreCodigo()).isNull();
        verify(repo, never()).bloquearEnOrden(any());
    }
}
