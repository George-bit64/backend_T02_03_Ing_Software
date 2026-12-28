package ec.edu.ups.sgrh.model;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Clave de {@link NocheReserva}.
 */
public record NocheReservaId(UUID reservaHabitacion, LocalDate fecha) implements Serializable {
}
