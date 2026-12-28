package ec.edu.ups.sgrh.model;

/**
 * Estados de una factura (RF-19, RF-22). RECHAZADA y ANULADA son finales.
 */
public enum EstadoFactura {
    GENERADA,
    PENDIENTE_ENVIO,
    ERROR_ENVIO,
    AUTORIZADA,
    RECHAZADA,
    ANULADA
}
