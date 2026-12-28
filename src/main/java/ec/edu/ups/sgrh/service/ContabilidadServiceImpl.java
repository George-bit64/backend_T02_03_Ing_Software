package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.AsientoContable;
import ec.edu.ups.sgrh.model.CuentaContable;
import ec.edu.ups.sgrh.model.FormaPago;
import ec.edu.ups.sgrh.model.Gasto;
import ec.edu.ups.sgrh.model.Ingreso;
import ec.edu.ups.sgrh.model.OperacionContable;
import ec.edu.ups.sgrh.model.Pago;
import ec.edu.ups.sgrh.model.ReglaContable;
import ec.edu.ups.sgrh.repository.AsientoContableRepository;
import ec.edu.ups.sgrh.repository.CuentaContableRepository;
import ec.edu.ups.sgrh.repository.IngresoRepository;
import ec.edu.ups.sgrh.repository.ReglaContableRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static ec.edu.ups.sgrh.config.ClockConfig.ZONA_HOTEL;

@Service
public class ContabilidadServiceImpl implements ContabilidadService {

    private final IngresoRepository ingresoRepository;
    private final AsientoContableRepository asientoContableRepository;
    private final ReglaContableRepository reglaContableRepository;
    private final CuentaContableRepository cuentaContableRepository;

    public ContabilidadServiceImpl(IngresoRepository ingresoRepository,
                                   AsientoContableRepository asientoContableRepository,
                                   ReglaContableRepository reglaContableRepository,
                                   CuentaContableRepository cuentaContableRepository) {
        this.ingresoRepository = ingresoRepository;
        this.asientoContableRepository = asientoContableRepository;
        this.reglaContableRepository = reglaContableRepository;
        this.cuentaContableRepository = cuentaContableRepository;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrarIngreso(Pago pago) {
        ReglaContable regla = buscarRegla(OperacionContable.PAGO, pago.getFormaPago());
        cuentaContableRepository.bloquearCompartidoEnOrden(
                List.of(regla.getCuentaDebe().getCodigo(), regla.getCuentaHaber().getCodigo()));
        verificarCuenta(regla.getCuentaDebe());
        verificarCuenta(regla.getCuentaHaber());

        // El día contable es el del hotel, no el de UTC.
        LocalDate fecha = pago.getFecha().atZoneSameInstant(ZONA_HOTEL).toLocalDate();
        Ingreso ingreso = new Ingreso();
        ingreso.setPago(pago);
        ingreso.setFecha(fecha);
        ingreso.setValor(pago.getValor());

        AsientoContable asiento = new AsientoContable();
        asiento.setIngreso(ingresoRepository.save(ingreso));
        asiento.setDetalle("Pago de la reserva " + pago.getReserva().getCodigo());
        guardar(asiento, fecha, regla.getCuentaDebe(), regla.getCuentaHaber(), pago.getValor());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void bloquearCuentasGasto(String cuentaCodigo, FormaPago formaPago) {
        Set<String> codigos = new HashSet<>();
        codigos.add(cuentaCodigo);
        reglasAplicables(OperacionContable.GASTO, formaPago)
                .forEach(r -> codigos.add(r.getCuentaHaber().getCodigo()));
        cuentaContableRepository.bloquearCompartidoEnOrden(codigos);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrarGasto(Gasto gasto) {
        CuentaContable haber = buscarRegla(OperacionContable.GASTO, gasto.getFormaPago()).getCuentaHaber();
        // Ya está bloqueada, salvo que la regla haya cambiado después de bloquearCuentasGasto.
        cuentaContableRepository.bloquearCompartidoEnOrden(List.of(haber.getCodigo()));
        verificarCuenta(haber);
        if (haber.getCodigo().equals(gasto.getCuenta().getCodigo())) {
            throw new ReglaNegocioException("La cuenta del gasto es la misma que la del haber de la regla contable",
                    "cuentaCodigo");
        }
        AsientoContable asiento = new AsientoContable();
        asiento.setGasto(gasto);
        // Sin el proveedor ni el concepto: el detalle se ve en el libro diario.
        asiento.setDetalle("Gasto con comprobante " + gasto.getNumeroComprobante());
        guardar(asiento, gasto.getFecha(), gasto.getCuenta(), haber, gasto.getValor());
    }

    /** Dos líneas por el mismo valor: el asiento siempre queda cuadrado. */
    private void guardar(AsientoContable asiento, LocalDate fecha, CuentaContable debe, CuentaContable haber,
                         BigDecimal valor) {
        asiento.setFecha(fecha);
        asiento.agregarDebe(debe, valor);
        asiento.agregarHaber(haber, valor);
        asientoContableRepository.save(asiento);
    }

    /**
     * Cada pago o gasto usa una sola regla: la de su forma de pago o, si no hay ninguna, la que no depende
     * de la forma de pago. Con varias en el mismo nivel no se puede saber cuál aplicar.
     */
    private ReglaContable buscarRegla(OperacionContable operacion, FormaPago formaPago) {
        List<ReglaContable> reglas = reglasAplicables(operacion, formaPago);
        if (reglas.isEmpty()) {
            throw new ReglaNegocioException("No hay una regla contable " + operacion + " para " + formaPago,
                    "formaPago");
        }
        if (reglas.size() > 1) {
            throw new ReglaNegocioException("Hay más de una regla contable " + operacion + " para " + formaPago,
                    "formaPago");
        }
        return reglas.getFirst();
    }

    private List<ReglaContable> reglasAplicables(OperacionContable operacion, FormaPago formaPago) {
        List<ReglaContable> propias = reglaContableRepository.findByOperacionAndFormaPago(operacion, formaPago);
        return propias.isEmpty() ? reglaContableRepository.findByOperacionAndFormaPagoIsNull(operacion) : propias;
    }

    private static void verificarCuenta(CuentaContable cuenta) {
        if (!cuenta.isActivo() || !cuenta.isEsMovimiento()) {
            throw new ReglaNegocioException("La cuenta " + cuenta.getCodigo()
                    + " de la regla contable debe estar activa y ser de movimiento", "formaPago");
        }
    }
}
