package ec.edu.ups.sgrh.model;

import java.io.Serializable;
import java.util.UUID;

/**
 * Clave de {@link LineaAsiento}.
 */
public record LineaAsientoId(UUID asiento, Integer orden) implements Serializable {
}
