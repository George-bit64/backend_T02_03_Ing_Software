package ec.edu.ups.sgrh.model;

/** Estado de una notificación por correo (RF-13). */
public enum EstadoNotificacion {
    /** Espera su próximo intento de envío. */
    PENDIENTE,
    /** El servidor de correo la aceptó. */
    ENVIADA,
    /** Agotó sus intentos; se puede reenviar a mano. */
    ERROR,
    /** No se envió porque la reserva ya estaba CANCELADA o NO_SHOW. */
    DESCARTADA
}
