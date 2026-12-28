package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.AsientoContable;
import ec.edu.ups.sgrh.model.CuentaContable;
import ec.edu.ups.sgrh.model.FormaPago;
import ec.edu.ups.sgrh.model.Ingreso;
import ec.edu.ups.sgrh.model.OperacionContable;
import ec.edu.ups.sgrh.model.Pago;
import ec.edu.ups.sgrh.model.ReglaContable;
import ec.edu.ups.sgrh.repository.AsientoContableRepository;
import ec.edu.ups.sgrh.repository.IngresoRepository;
import ec.edu.ups.sgrh.repository.ReglaContableRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static ec.edu.ups.sgrh.config.ClockConfig.ZONA_HOTEL;

@Service
public class ContabilidadServiceImpl implements ContabilidadService {

    private final IngresoRepository ingresoRepository;
    private final AsientoContableRepository asientoContableRepository;
    private final ReglaContableRepository reglaContableRepository;

    public ContabilidadServiceImpl(IngresoRepository ingresoRepository,
                                   AsientoContableRepository asientoContableRepository,
                                   ReglaContableRepository reglaContableRepository) {
        this.ingresoRepository = ingresoRepository;
        this.asientoContableRepository = asientoContableRepository;
        this.reglaContableRepository = reglaContableRepository;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrarIngreso(Pago pago) {
        ReglaContable regla = buscarReglaDePago(pago.getFormaPago());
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
        asiento.setFecha(fecha);
        asiento.setDetalle("Pago de la reserva " + pago.getReserva().getCodigo());
        asiento.agregarDebe(regla.getCuentaDebe(), pago.getValor());
        asiento.agregarHaber(regla.getCuentaHaber(), pago.getValor());
        asientoContableRepository.save(asiento);
    }

    /**
     * Cada pago usa una sola regla: la de su forma de pago o, si no hay ninguna, la que no depende
     * de la forma de pago. Con varias en el mismo nivel no se puede saber cuál aplicar.
     */
    private ReglaContable buscarReglaDePago(FormaPago formaPago) {
        List<ReglaContable> reglas = reglaContableRepository
                .findByOperacionAndFormaPago(OperacionContable.PAGO, formaPago);
        if (reglas.isEmpty()) {
            reglas = reglaContableRepository.findByOperacionAndFormaPagoIsNull(OperacionContable.PAGO);
        }
        if (reglas.isEmpty()) {
            throw new ReglaNegocioException("No hay una regla contable para pagos con " + formaPago, "formaPago");
        }
        if (reglas.size() > 1) {
            throw new ReglaNegocioException("Hay más de una regla contable para pagos con " + formaPago,
                    "formaPago");
        }
        return reglas.getFirst();
    }

    private static void verificarCuenta(CuentaContable cuenta) {
        if (!cuenta.isActivo() || !cuenta.isEsMovimiento()) {
            throw new ReglaNegocioException("La cuenta " + cuenta.getCodigo()
                    + " de la regla contable debe estar activa y ser de movimiento", "formaPago");
        }
    }
}
