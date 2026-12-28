package ec.edu.ups.sgrh.model;

/**
 * Operaciones que generan un asiento contable mediante una {@link ReglaContable} (RF-25).
 * La penalidad y las notas de crédito no generan asiento.
 */
public enum OperacionContable {
    PAGO,
    GASTO
}
