package ec.edu.ups.sgrh.model;

/** Estado de una nota de crédito (RF-22). Solo AUTORIZADA es final. */
public enum EstadoNotaCredito {
    /** Guardada, sin respuesta del SRI. Se reenvía a mano. */
    PENDIENTE_ENVIO,
    /** Su factura quedó ANULADA. */
    AUTORIZADA,
    /** El SRI la rechazó; se puede reenviar. */
    RECHAZADA
}
