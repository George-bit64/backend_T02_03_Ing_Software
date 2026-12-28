package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.TipoHabitacionRequest;
import ec.edu.ups.sgrh.response.TipoHabitacionResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Tipos de habitación (RF-09). Todo cambio queda en la bitácora (RNF-06) a nombre de
 * {@code actorId}.
 */
public interface TipoHabitacionService {

    TipoHabitacionResponse crear(TipoHabitacionRequest request, UUID actorId);

    List<TipoHabitacionResponse> listar(Pageable pageable);

    TipoHabitacionResponse obtener(UUID id);

    TipoHabitacionResponse actualizar(UUID id, TipoHabitacionRequest request, UUID actorId);
}
