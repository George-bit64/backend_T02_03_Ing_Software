package ec.edu.ups.sgrh.model;

/**
 * Estados de una {@link Reserva} (T02_02, Tabla 14).
 */
public enum EstadoReserva {
    PENDIENTE,
    CONFIRMADA,
    EN_CURSO,
    FINALIZADA,
    CANCELADA,
    NO_SHOW
}
