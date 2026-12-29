package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.CuentaContable;
import ec.edu.ups.sgrh.model.FormaPago;
import ec.edu.ups.sgrh.model.Gasto;
import ec.edu.ups.sgrh.model.TipoCuenta;
import ec.edu.ups.sgrh.repository.CuentaContableRepository;
import ec.edu.ups.sgrh.repository.GastoRepository;
import ec.edu.ups.sgrh.request.GastoRequest;
import ec.edu.ups.sgrh.response.GastoResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GastoServiceImplTest {

    /** 29/12 en UTC, pero todavía 28/12 en el hotel. */
    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-29T03:00:00Z"), ZoneId.of("America/Guayaquil"));
    private static final LocalDate HOY = LocalDate.of(2026, 12, 28);

    private final UUID actor = UUID.randomUUID();
    private final GastoRepository gastos = mock(GastoRepository.class);
    private final CuentaContableRepository cuentas = mock(CuentaContableRepository.class);
    private final ContabilidadService contabilidad = mock(ContabilidadService.class);
    private final RegistroBitacoraService bitacora = mock(RegistroBitacoraService.class);
    private final GastoServiceImpl service = new GastoServiceImpl(gastos, cuentas, contabilidad, bitacora, RELOJ);
    private final CuentaContable cuenta = new CuentaContable();

    @BeforeEach
    void preparar() {
        cuenta.setCodigo("5.1");
        cuenta.setTipo(TipoCuenta.GASTO);
        cuenta.setEsMovimiento(true);
        when(cuentas.findById("5.1")).thenReturn(Optional.of(cuenta));
        when(gastos.save(any(Gasto.class))).thenAnswer(inv -> {
            Gasto g = inv.getArgument(0);
            g.setId(UUID.randomUUID());
            return g;
        });
    }

    private GastoResponse registrar(LocalDate fecha, String cuentaCodigo, String valor) {
        return service.registrar(new GastoRequest(fecha, " Proveedor ", " Concepto ", cuentaCodigo,
                new BigDecimal(valor), " F-1 ", FormaPago.TARJETA), actor);
    }

    private void rechaza(String campo, LocalDate fecha, String cuentaCodigo, String valor) {
        assertEquals(campo, assertThrows(ReglaNegocioException.class,
                () -> registrar(fecha, cuentaCodigo, valor)).getCampo());
        verify(contabilidad, never()).registrarGasto(any());
        verifyNoInteractions(gastos, bitacora);
    }

    @Test
    void registraElGastoDeHoyConSuAsientoYSuBitacora() {
        GastoResponse r = registrar(HOY, "5.1", "45.5");
        assertEquals("Proveedor|Concepto|F-1|45.50|5.1|TARJETA", String.join("|", r.proveedor(), r.concepto(),
                r.numeroComprobante(), r.valor().toString(), r.cuentaCodigo(), r.formaPago()));
        verify(contabilidad).registrarGasto(any(Gasto.class));
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "Gasto", r.id().toString());
        assertFalse(r.toString().contains("Proveedor") || r.toString().contains("Concepto"));
    }

    @Test
    void rechazaFechaFuturaValorNoPositivoYCuentaInexistente() {
        rechaza("fecha", HOY.plusDays(1), "5.1", "1");
        rechaza("valor", HOY, "5.1", "0");
        rechaza("valor", HOY, "5.1", "-0.01");
        rechaza("cuentaCodigo", HOY, "5.9", "1");
    }

    @ParameterizedTest
    @EnumSource(value = TipoCuenta.class, names = "GASTO", mode = EnumSource.Mode.EXCLUDE)
    void rechazaCuentasDeOtroTipo(TipoCuenta tipo) {
        cuenta.setTipo(tipo);
        rechaza("cuentaCodigo", HOY, "5.1", "1");
    }

    @Test
    void rechazaCuentasInactivasOQueNoSonDeMovimiento() {
        cuenta.setActivo(false);
        rechaza("cuentaCodigo", HOY, "5.1", "1");
        cuenta.setActivo(true);
        cuenta.setEsMovimiento(false);
        rechaza("cuentaCodigo", HOY, "5.1", "1");
    }

    @Test
    void rechazaUnComprobanteRepetido() {
        when(gastos.existeComprobante("Proveedor", "F-1")).thenReturn(true);
        assertEquals("numeroComprobante", assertThrows(ConflictoException.class,
                () -> registrar(HOY, "5.1", "1")).getCampo());
        verify(gastos, never()).save(any());
        verify(contabilidad, never()).registrarGasto(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void consultasInvalidas() {
        assertEquals("hasta", assertThrows(ReglaNegocioException.class,
                () -> service.listar(HOY, HOY.minusDays(1), PageRequest.of(0, 20))).getCampo());
        assertThrows(RecursoNoEncontradoException.class, () -> service.obtener(UUID.randomUUID()));
    }

    /** A-08: la cuenta se bloquea antes de leerla, para que no cambie entre la validación y el guardado. */
    @Test
    void bloqueaLasCuentasAntesDeLeerlasYGuarda() {
        GastoResponse r = registrar(HOY, "5.1", "45.50");
        InOrder orden = inOrder(contabilidad, cuentas, gastos, bitacora);
        orden.verify(contabilidad).bloquearCuentasGasto("5.1", FormaPago.TARJETA);
        orden.verify(cuentas).findById("5.1");
        orden.verify(gastos).existeComprobante("Proveedor", "F-1");
        orden.verify(gastos).save(any(Gasto.class));
        orden.verify(contabilidad).registrarGasto(any(Gasto.class));
        orden.verify(bitacora).registrar(actor, AccionBitacora.CREAR, "Gasto", r.id().toString());
    }

    @Test
    void siFallaElAsientoElErrorLlegaYNoQuedaBitacora() {
        ReglaNegocioException error = new ReglaNegocioException("No hay regla contable", "formaPago");
        doThrow(error).when(contabilidad).registrarGasto(any(Gasto.class));
        assertThatExceptionOfType(ReglaNegocioException.class)
                .isThrownBy(() -> registrar(HOY, "5.1", "45.50")).isSameAs(error);
        verifyNoInteractions(bitacora);
    }

    private Gasto guardado() {
        Gasto g = new Gasto();
        g.setId(UUID.randomUUID());
        g.setCuenta(cuenta);
        g.setFecha(HOY);
        g.setProveedor("Proveedor");
        g.setConcepto("Concepto");
        g.setValor(new BigDecimal("45.50"));
        g.setNumeroComprobante("F-1");
        g.setFormaPago(FormaPago.EFECTIVO);
        return g;
    }

    private static GastoResponse esperado(Gasto g) {
        return new GastoResponse(g.getId(), HOY, "Proveedor", "Concepto", "5.1", new BigDecimal("45.50"), "F-1",
                "EFECTIVO");
    }

    /** Una fecha omitida equivale a no limitar por ese lado; el orden siempre es el mismo. */
    @ParameterizedTest
    @CsvSource({
            "          ,           , 0001-01-01, 9999-12-31",
            "2026-12-01,           , 2026-12-01, 9999-12-31",
            "          , 2026-12-28, 0001-01-01, 2026-12-28",
            "2026-12-28, 2026-12-28, 2026-12-28, 2026-12-28"
    })
    void listarAplicaElRangoYUnOrdenFijo(LocalDate desde, LocalDate hasta, LocalDate desdeReal, LocalDate hastaReal) {
        Gasto g = guardado();
        when(gastos.findByFechaBetween(desdeReal, hastaReal, PageRequest.of(1, 5, Sort.by("fecha", "id"))))
                .thenReturn(new PageImpl<>(List.of(g)));
        assertThat(service.listar(desde, hasta, PageRequest.of(1, 5, Sort.by("proveedor"))))
                .containsExactly(esperado(g));
    }

    @Test
    void obtenerDevuelveElGastoGuardado() {
        Gasto g = guardado();
        when(gastos.findById(g.getId())).thenReturn(Optional.of(g));
        assertThat(service.obtener(g.getId())).isEqualTo(esperado(g));
    }
}
