package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.model.Pago;

/**
 * Generación automática de ingresos y asientos (RF-23, RF-25).
 */
public interface ContabilidadService {

    /**
     * Registra el ingreso del pago y su asiento. Debe llamarse dentro de la transacción que guarda
     * el pago: si no hay una regla contable aplicable, falla y no se guarda nada.
     */
    void registrarIngreso(Pago pago);
}
