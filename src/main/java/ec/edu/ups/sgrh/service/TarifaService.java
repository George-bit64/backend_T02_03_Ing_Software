package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.TarifaRequest;
import ec.edu.ups.sgrh.response.TarifaResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Tarifas por tipo de habitación y temporada (RF-09). Todo cambio queda en la bitácora (RNF-06) a nombre de
 * {@code actorId}.
 */
public interface TarifaService {

    TarifaResponse crear(TarifaRequest request, UUID actorId);

    /** Lista las tarifas; con {@code tipoId} nulo, las de todos los tipos. */
    List<TarifaResponse> listar(UUID tipoId, Pageable pageable);

    TarifaResponse obtener(UUID id);

    TarifaResponse actualizar(UUID id, TarifaRequest request, UUID actorId);
}
