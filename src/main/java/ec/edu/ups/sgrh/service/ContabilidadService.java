package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.model.Gasto;
import ec.edu.ups.sgrh.model.Pago;

/**
 * Generación automática de ingresos y asientos (RF-23, RF-24, RF-25).
 */
public interface ContabilidadService {

    /**
     * Registra el ingreso del pago y su asiento. Debe llamarse dentro de la transacción que guarda
     * el pago: si no hay una regla contable aplicable, falla y no se guarda nada.
     */
    void registrarIngreso(Pago pago);

    /**
     * Registra el asiento de un gasto: al debe, la cuenta del gasto; al haber, la del haber de la
     * regla GASTO de su forma de pago. La cuenta del debe de esa regla se ignora (P-16). Debe
     * llamarse dentro de la transacción que guarda el gasto.
     */
    void registrarGasto(Gasto gasto);
}
