package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.CuentaContable;
import ec.edu.ups.sgrh.model.FormaPago;
import ec.edu.ups.sgrh.model.OperacionContable;
import ec.edu.ups.sgrh.model.ReglaContable;
import ec.edu.ups.sgrh.model.TipoCuenta;
import ec.edu.ups.sgrh.repository.CuentaContableRepository;
import ec.edu.ups.sgrh.repository.ReglaContableRepository;
import ec.edu.ups.sgrh.request.ReglaContableRequest;
import ec.edu.ups.sgrh.response.ReglaContableResponse;
import jakarta.validation.constraints.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReglaContableServiceImplTest {

    private final UUID actor = UUID.randomUUID();

    private ReglaContableRepository repo;
    private CuentaContableRepository cuentas;
    private RegistroBitacoraService bitacora;
    private ReglaContableServiceImpl service;

    @BeforeEach
    void preparar() {
        repo = mock(ReglaContableRepository.class);
        cuentas = mock(CuentaContableRepository.class);
        bitacora = mock(RegistroBitacoraService.class);
        service = new ReglaContableServiceImpl(repo, cuentas, bitacora);
        when(repo.save(any(ReglaContable.class))).thenAnswer(inv -> {
            ReglaContable r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(UUID.randomUUID());
            }
            return r;
        });
        when(cuentas.bloquearEnOrden(any())).thenAnswer(inv -> inv.<Collection<String>>getArgument(0).stream()
                .flatMap(codigo -> cuentas.findById(codigo).stream()).toList());
        cuenta("1.1.01", true, true);
        cuenta("4.1.01", true, true);
        cuenta("1", false, true);
        cuenta("1.1.99", true, false);
    }

    private CuentaContable cuenta(String codigo, boolean esMovimiento, boolean activa) {
        CuentaContable c = new CuentaContable();
        c.setCodigo(codigo);
        c.setNombre("Cuenta " + codigo);
        c.setTipo(TipoCuenta.ACTIVO);
        c.setEsMovimiento(esMovimiento);
        c.setActivo(activa);
        when(cuentas.findById(codigo)).thenReturn(Optional.of(c));
        return c;
    }

    private static ReglaContableRequest request(String debe, String haber) {
        return new ReglaContableRequest("PAGO", FormaPago.EFECTIVO, debe, haber);
    }

    private void rechaza(String debe, String haber, String campo) {
        ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
                () -> service.crear(request(debe, haber), actor));
        assertEquals(campo, ex.getCampo());
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void crearGuardaReglaYRegistraBitacora() {
        ReglaContableResponse r = service.crear(request("1.1.01", "4.1.01"), actor);

        assertEquals("PAGO", r.operacion());
        assertEquals("EFECTIVO", r.formaPago());
        assertEquals("1.1.01", r.cuentaDebeCodigo());
        assertEquals("4.1.01", r.cuentaHaberCodigo());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "ReglaContable", r.id().toString());
    }

    @Test
    void crearAdmiteReglaSinFormaDePago() {
        assertNull(service.crear(new ReglaContableRequest("GASTO", null, "1.1.01", "4.1.01"), actor).formaPago());
    }

    @Test
    void rechazaCuentasInexistentes() {
        rechaza("9", "4.1.01", "cuentaDebeCodigo");
        rechaza("1.1.01", "9", "cuentaHaberCodigo");
    }

    @Test
    void rechazaCuentasQueNoSonDeMovimiento() {
        rechaza("1", "4.1.01", "cuentaDebeCodigo");
        rechaza("1.1.01", "1", "cuentaHaberCodigo");
    }

    @Test
    void rechazaCuentasInactivas() {
        rechaza("1.1.99", "4.1.01", "cuentaDebeCodigo");
        rechaza("1.1.01", "1.1.99", "cuentaHaberCodigo");
    }

    @Test
    void rechazaLaMismaCuentaEnDebeYHaber() {
        rechaza("1.1.01", "1.1.01", "cuentaHaberCodigo");
    }

    /** El patrón del request y la enumeración deben admitir exactamente los mismos valores. */
    @Test
    void elRequestAdmiteSoloLosValoresDeLaEnumeracion() throws Exception {
        String patron = ReglaContableRequest.class.getDeclaredField("operacion")
                .getAnnotation(Pattern.class).regexp();
        assertEquals(Arrays.stream(OperacionContable.values()).map(Enum::name).toList(),
                List.of(patron.split("\\|")));
    }

    @Test
    void actualizarReemplazaDatosYRegistraBitacora() {
        UUID id = service.crear(request("1.1.01", "4.1.01"), actor).id();
        ReglaContable regla = new ReglaContable();
        regla.setId(id);
        when(repo.findById(id)).thenReturn(Optional.of(regla));

        ReglaContableResponse r = service.actualizar(id, request("4.1.01", "1.1.01"), actor);

        assertEquals(id, r.id());
        assertEquals("4.1.01", r.cuentaDebeCodigo());
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "ReglaContable", id.toString());
    }

    @Test
    void actualizarConCuentaInvalidaNoModificaLaRegla() {
        UUID id = UUID.randomUUID();
        ReglaContable regla = new ReglaContable();
        regla.setOperacion(OperacionContable.GASTO);
        when(repo.findById(id)).thenReturn(Optional.of(regla));

        assertThrows(ReglaNegocioException.class, () -> service.actualizar(id, request("1.1.01", "1"), actor));

        assertEquals(OperacionContable.GASTO, regla.getOperacion());
        assertNull(regla.getCuentaDebe());
        verifyNoInteractions(bitacora);
    }

    @Test
    void reglaInexistenteNoSeEncuentra() {
        UUID id = UUID.randomUUID();
        assertThrows(RecursoNoEncontradoException.class, () -> service.obtener(id));
        assertThrows(RecursoNoEncontradoException.class,
                () -> service.actualizar(id, request("1.1.01", "4.1.01"), actor));
    }

    @Test
    void listarUsaOrdenFijo() {
        ReglaContable regla = new ReglaContable();
        regla.setId(UUID.randomUUID());
        regla.setOperacion(OperacionContable.GASTO);
        regla.setCuentaDebe(cuenta("5.1", true, true));
        regla.setCuentaHaber(cuenta("1.2", true, true));
        when(repo.findAll(PageRequest.of(0, 10, Sort.by("operacion", "formaPago", "id"))))
                .thenReturn(new PageImpl<>(List.of(regla)));

        assertEquals("5.1", service.listar(PageRequest.of(0, 10, Sort.by("otra"))).getFirst().cuentaDebeCodigo());
    }

    @Test
    void obtenerYListarDevuelvenTodosLosDatosDeLaRegla() {
        ReglaContable general = new ReglaContable();
        general.setId(UUID.randomUUID());
        general.setOperacion(OperacionContable.GASTO);
        general.setCuentaDebe(cuenta("5.1", true, true));
        general.setCuentaHaber(cuenta("1.2", true, true));
        when(repo.findById(general.getId())).thenReturn(Optional.of(general));
        when(repo.findAll(PageRequest.of(1, 5, Sort.by("operacion", "formaPago", "id"))))
                .thenReturn(new PageImpl<>(List.of(general)));
        ReglaContableResponse esperada = new ReglaContableResponse(general.getId(), "GASTO", null, "5.1", "1.2");
        assertThat(service.obtener(general.getId())).isEqualTo(esperada);
        assertThat(service.listar(PageRequest.of(1, 5))).containsExactly(esperada);

        general.setFormaPago(FormaPago.TARJETA);
        assertThat(service.obtener(general.getId()).formaPago()).isEqualTo("TARJETA");
    }

    /** A-08: hasta guardar la regla, nadie puede desactivar sus cuentas. */
    @Test
    void crearYActualizarBloqueanLasDosCuentasALaVezAntesDeGuardar() {
        UUID id = service.crear(request("1.1.01", "4.1.01"), actor).id();
        ReglaContable existente = new ReglaContable();
        existente.setId(id);
        when(repo.findById(id)).thenReturn(Optional.of(existente));
        service.actualizar(id, request("4.1.01", "1.1.01"), actor);
        InOrder orden = inOrder(cuentas, repo);
        orden.verify(cuentas).bloquearEnOrden(List.of("1.1.01", "4.1.01"));
        orden.verify(repo).save(any());
        orden.verify(cuentas).bloquearEnOrden(List.of("4.1.01", "1.1.01"));
        orden.verify(repo).save(existente);
    }
}
