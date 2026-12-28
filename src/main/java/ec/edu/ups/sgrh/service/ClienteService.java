package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.ClienteRequest;
import ec.edu.ups.sgrh.response.ClienteResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Gestión de clientes (RF-05, RF-06, RF-08). Todo cambio queda en la bitácora (RNF-06) a nombre de
 * {@code actorId}, con el UUID del cliente y nunca su identificación (RNF-07).
 */
public interface ClienteService {

    ClienteResponse crear(ClienteRequest request, UUID actorId);

    /** Lista los clientes; si {@code busqueda} tiene texto, filtra por identificación o nombres. */
    List<ClienteResponse> listar(String busqueda, Pageable pageable);

    ClienteResponse obtener(UUID id);

    ClienteResponse actualizar(UUID id, ClienteRequest request, UUID actorId);
}
