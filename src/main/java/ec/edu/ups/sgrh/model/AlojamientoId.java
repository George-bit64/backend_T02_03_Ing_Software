package ec.edu.ups.sgrh.model;

import java.io.Serializable;
import java.util.UUID;

/**
 * Clave de {@link Alojamiento}.
 */
public record AlojamientoId(UUID reservaHabitacion, UUID huesped) implements Serializable {
}
