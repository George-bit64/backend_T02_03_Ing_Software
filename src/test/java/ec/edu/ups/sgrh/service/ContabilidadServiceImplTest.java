package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.AsientoContable;
import ec.edu.ups.sgrh.model.CuentaContable;
import ec.edu.ups.sgrh.model.FormaPago;
import ec.edu.ups.sgrh.model.Gasto;
import ec.edu.ups.sgrh.model.Ingreso;
import ec.edu.ups.sgrh.model.LineaAsiento;
import ec.edu.ups.sgrh.model.OperacionContable;
import ec.edu.ups.sgrh.model.Pago;
import ec.edu.ups.sgrh.model.ReglaContable;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.repository.AsientoContableRepository;
import ec.edu.ups.sgrh.repository.CuentaContableRepository;
import ec.edu.ups.sgrh.repository.IngresoRepository;
import ec.edu.ups.sgrh.repository.ReglaContableRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ContabilidadServiceImplTest {

    private final IngresoRepository ingresos = mock(IngresoRepository.class);
    private final AsientoContableRepository asientos = mock(AsientoContableRepository.class);
    private final ReglaContableRepository reglas = mock(ReglaContableRepository.class);
    private final CuentaContableRepository cuentas = mock(CuentaContableRepository.class);
    private final ContabilidadServiceImpl service =
            new ContabilidadServiceImpl(ingresos, asientos, reglas, cuentas);
    private final Pago pago = new Pago();

    @BeforeEach
    void preparar() {
        Reserva reserva = new Reserva();
        reserva.setCodigo("RES-ABCD2345");
        pago.setReserva(reserva);
        pago.setFormaPago(FormaPago.EFECTIVO);
        pago.setValor(new BigDecimal("20.00"));
        // 29/12 en UTC, pero todavía 28/12 en el hotel.
        pago.setFecha(OffsetDateTime.parse("2026-12-29T03:00:00Z"));
        when(ingresos.save(any(Ingreso.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static ReglaContable regla(String debe) {
        ReglaContable r = new ReglaContable();
        r.setCuentaDebe(cuenta(debe));
        r.setCuentaHaber(cuenta("4.1"));
        return r;
    }

    private static CuentaContable cuenta(String codigo) {
        CuentaContable c = new CuentaContable();
        c.setCodigo(codigo);
        c.setEsMovimiento(true);
        return c;
    }

    private void deEfectivo(ReglaContable... r) {
        when(reglas.findByOperacionAndFormaPago(OperacionContable.PAGO, FormaPago.EFECTIVO)).thenReturn(List.of(r));
    }

    private void generales(ReglaContable... r) {
        when(reglas.findByOperacionAndFormaPagoIsNull(OperacionContable.PAGO)).thenReturn(List.of(r));
    }

    private AsientoContable asiento() {
        service.registrarIngreso(pago);
        ArgumentCaptor<AsientoContable> captor = ArgumentCaptor.forClass(AsientoContable.class);
        verify(asientos).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void laReglaDeLaFormaDePagoTienePrioridad() {
        deEfectivo(regla("1.1"));
        generales(regla("1.2"), regla("1.3"));

        AsientoContable a = asiento();

        assertSame(pago, a.getIngreso().getPago());
        assertEquals(new BigDecimal("20.00"), a.getIngreso().getValor());
        assertEquals(LocalDate.of(2026, 12, 28), a.getFecha());
        assertEquals(LocalDate.of(2026, 12, 28), a.getIngreso().getFecha());
        assertEquals("Pago de la reserva RES-ABCD2345", a.getDetalle());
        assertEquals(List.of("1 1.1 20.00 0", "2 4.1 0 20.00"), a.getLineas().stream()
                .map(l -> l.getOrden() + " " + l.getCuenta().getCodigo() + " " + l.getDebe() + " " + l.getHaber())
                .toList());
        assertEquals(List.of(a, a), a.getLineas().stream().map(LineaAsiento::getAsiento).toList());
    }

    @Test
    void sinReglaPropiaUsaLaGeneral() {
        generales(regla("1.2"));
        assertEquals("1.2", asiento().getLineas().getFirst().getCuenta().getCodigo());
    }

    @Test
    void ningunaOVariasReglasRechazan() {
        rechaza();
        generales(regla("1.1"), regla("1.2"));
        rechaza();
        generales(regla("1.1"));
        deEfectivo(regla("1.1"), regla("1.2"));
        rechaza();
    }

    @Test
    void cuentasInactivasOQueNoSonDeMovimientoRechazan() {
        ReglaContable inactiva = regla("1.1");
        inactiva.getCuentaDebe().setActivo(false);
        deEfectivo(inactiva);
        rechaza();
        ReglaContable agrupadora = regla("1.1");
        agrupadora.getCuentaHaber().setEsMovimiento(false);
        deEfectivo(agrupadora);
        rechaza();
    }

    private void rechaza() {
        assertEquals("formaPago",
                assertThrows(ReglaNegocioException.class, () -> service.registrarIngreso(pago)).getCampo());
        verifyNoInteractions(ingresos, asientos);
    }

    // ---------- Gastos ----------

    private static Gasto gasto() {
        Gasto g = new Gasto();
        g.setCuenta(cuenta("5.1"));
        g.setFecha(LocalDate.of(2026, 12, 1));
        g.setProveedor("Proveedor privado");
        g.setConcepto("Concepto privado");
        g.setValor(new BigDecimal("45.50"));
        g.setNumeroComprobante("FAC-1");
        g.setFormaPago(FormaPago.EFECTIVO);
        return g;
    }

    private void reglasDeGasto(List<ReglaContable> propias, ReglaContable... generales) {
        when(reglas.findByOperacionAndFormaPago(OperacionContable.GASTO, FormaPago.EFECTIVO)).thenReturn(propias);
        when(reglas.findByOperacionAndFormaPagoIsNull(OperacionContable.GASTO)).thenReturn(List.of(generales));
    }

    /** El debe de la regla se ignora, aunque su cuenta ya no se pueda usar. */
    @Test
    void elGastoCargaSuCuentaYAbonaLaDelHaberDeLaRegla() {
        ReglaContable propia = regla("9.9");
        propia.getCuentaDebe().setActivo(false);
        reglasDeGasto(List.of(propia), regla("1.1"), regla("1.2"));
        Gasto gasto = gasto();
        service.registrarGasto(gasto);
        ArgumentCaptor<AsientoContable> captor = ArgumentCaptor.forClass(AsientoContable.class);
        verify(asientos).save(captor.capture());
        AsientoContable a = captor.getValue();
        assertSame(gasto, a.getGasto());
        assertEquals(LocalDate.of(2026, 12, 1), a.getFecha());
        assertEquals("Gasto con comprobante FAC-1", a.getDetalle());
        assertEquals(List.of("1 5.1 45.50 0", "2 4.1 0 45.50"), a.getLineas().stream()
                .map(l -> l.getOrden() + " " + l.getCuenta().getCodigo() + " " + l.getDebe() + " " + l.getHaber())
                .toList());
        verifyNoInteractions(ingresos);
    }

    @Test
    void elGastoRechazaReglasOCuentasQueNoSePuedenUsar() {
        deEfectivo(regla("1.1"));
        reglasDeGasto(List.of());
        rechazaGasto("formaPago");
        reglasDeGasto(List.of(), regla("1.1"), regla("1.2"));
        rechazaGasto("formaPago");
        reglasDeGasto(List.of(regla("1.1"), regla("1.2")), regla("1.1"));
        rechazaGasto("formaPago");
        ReglaContable inactiva = regla("1.1");
        inactiva.getCuentaHaber().setActivo(false);
        reglasDeGasto(List.of(inactiva));
        rechazaGasto("formaPago");
        ReglaContable misma = regla("1.1");
        misma.setCuentaHaber(cuenta("5.1"));
        reglasDeGasto(List.of(misma));
        rechazaGasto("cuentaCodigo");
    }

    private void rechazaGasto(String campo) {
        assertEquals(campo,
                assertThrows(ReglaNegocioException.class, () -> service.registrarGasto(gasto())).getCampo());
        verifyNoInteractions(asientos);
    }

    // ---------- Bloqueos y transacción (A-08, RF-21, RF-25) ----------

    /** Hasta confirmar el asiento, nadie puede desactivar sus cuentas. */
    @Test
    void elIngresoBloqueaSusDosCuentasALaVezAntesDeGuardar() {
        deEfectivo(regla("1.1"));
        service.registrarIngreso(pago);
        InOrder orden = inOrder(cuentas, ingresos, asientos);
        orden.verify(cuentas).bloquearCompartidoEnOrden(List.of("1.1", "4.1"));
        orden.verify(ingresos).save(any());
        orden.verify(asientos).save(any());
    }

    @Test
    void elGastoVuelveABloquearLaCuentaDelHaberAntesDeGuardar() {
        reglasDeGasto(List.of(regla("9.9")));
        service.registrarGasto(gasto());
        InOrder orden = inOrder(cuentas, asientos);
        orden.verify(cuentas).bloquearCompartidoEnOrden(List.of("4.1"));
        orden.verify(asientos).save(any());
    }

    /** Todas en una sola llamada, para que el orden sea siempre el mismo y no haya interbloqueos. */
    @Test
    void bloquearCuentasGastoIncluyeLaDelGastoYLasDelHaberAplicables() {
        ReglaContable otra = regla("1.1");
        otra.setCuentaHaber(cuenta("1.2"));
        ReglaContable general = regla("1.1");
        general.setCuentaHaber(cuenta("1.3"));
        reglasDeGasto(List.of(regla("1.1"), otra), general);
        service.bloquearCuentasGasto("5.1", FormaPago.EFECTIVO);
        verify(cuentas).bloquearCompartidoEnOrden(Set.of("5.1", "4.1", "1.2"));

        reglasDeGasto(List.of(), general);
        service.bloquearCuentasGasto("5.1", FormaPago.EFECTIVO);
        verify(cuentas).bloquearCompartidoEnOrden(Set.of("5.1", "1.3"));

        // Sin reglas no falla aquí: el rechazo lo da registrarGasto.
        reglasDeGasto(List.of());
        service.bloquearCuentasGasto("5.1", FormaPago.EFECTIVO);
        verify(cuentas).bloquearCompartidoEnOrden(Set.of("5.1"));
        verifyNoInteractions(ingresos, asientos);
    }

    /** Pago, ingreso y asiento se guardan juntos: se exige la transacción de quien llama. */
    @Test
    void todasLasOperacionesExigenUnaTransaccionYaAbierta() {
        assertThat(ContabilidadServiceImpl.class.getDeclaredMethods())
                .filteredOn(metodo -> Modifier.isPublic(metodo.getModifiers())).hasSize(3)
                .allSatisfy(metodo -> assertThat(metodo.getAnnotation(Transactional.class).propagation())
                        .isEqualTo(Propagation.MANDATORY));
    }
}
