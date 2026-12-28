package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.AsientoContable;
import ec.edu.ups.sgrh.model.CuentaContable;
import ec.edu.ups.sgrh.model.FormaPago;
import ec.edu.ups.sgrh.model.Ingreso;
import ec.edu.ups.sgrh.model.LineaAsiento;
import ec.edu.ups.sgrh.model.OperacionContable;
import ec.edu.ups.sgrh.model.Pago;
import ec.edu.ups.sgrh.model.ReglaContable;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.repository.AsientoContableRepository;
import ec.edu.ups.sgrh.repository.IngresoRepository;
import ec.edu.ups.sgrh.repository.ReglaContableRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ContabilidadServiceImplTest {

    private final IngresoRepository ingresos = mock(IngresoRepository.class);
    private final AsientoContableRepository asientos = mock(AsientoContableRepository.class);
    private final ReglaContableRepository reglas = mock(ReglaContableRepository.class);
    private final ContabilidadServiceImpl service = new ContabilidadServiceImpl(ingresos, asientos, reglas);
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
}
