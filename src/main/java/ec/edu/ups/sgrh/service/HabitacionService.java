package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.HabitacionRequest;
import ec.edu.ups.sgrh.response.HabitacionResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Habitaciones (RF-09). Todo cambio queda en la bitácora (RNF-06) a nombre de
 * {@code actorId}.
 */
public interface HabitacionService {

    HabitacionResponse crear(HabitacionRequest request, UUID actorId);

    /** Lista las habitaciones; los filtros nulos no se aplican. {@code estado} es un EstadoHabitacion. */
    List<HabitacionResponse> listar(UUID tipoId, String estado, Pageable pageable);

    HabitacionResponse obtener(UUID id);

    HabitacionResponse actualizar(UUID id, HabitacionRequest request, UUID actorId);

    /** Pasa de DISPONIBLE a MANTENIMIENTO, o al revés (P-12). */
    HabitacionResponse cambiarMantenimiento(UUID id, boolean mantenimiento, UUID actorId);

    /** Pasa de EN_LIMPIEZA a DISPONIBLE (RF-18). */
    HabitacionResponse terminarLimpieza(UUID id, UUID actorId);
}
