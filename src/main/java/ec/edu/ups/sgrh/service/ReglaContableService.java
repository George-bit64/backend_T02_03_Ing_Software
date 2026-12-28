package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.ReglaContableRequest;
import ec.edu.ups.sgrh.response.ReglaContableResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Reglas contables que parametrizan los asientos automáticos (RF-03, RF-25). Todo cambio queda en
 * la bitácora (RNF-06) a nombre de {@code actorId}.
 */
public interface ReglaContableService {

    ReglaContableResponse crear(ReglaContableRequest request, UUID actorId);

    List<ReglaContableResponse> listar(Pageable pageable);

    ReglaContableResponse obtener(UUID id);

    ReglaContableResponse actualizar(UUID id, ReglaContableRequest request, UUID actorId);
}
