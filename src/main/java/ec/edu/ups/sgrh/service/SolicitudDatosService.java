package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.SolicitudDatosRequest;
import ec.edu.ups.sgrh.response.SolicitudDatosResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Solicitudes de eliminación o rectificación de datos personales (RF-08). Solo dejan constancia:
 * no borran ni anonimizan (P-13), y la rectificación se hace al editar el cliente.
 */
public interface SolicitudDatosService {

    SolicitudDatosResponse registrar(UUID clienteId, SolicitudDatosRequest request, UUID actorId);

    List<SolicitudDatosResponse> listar(UUID clienteId, Pageable pageable);

    /** Pasa una solicitud PENDIENTE a ATENDIDA. */
    SolicitudDatosResponse atender(UUID clienteId, UUID id, UUID actorId);
}
