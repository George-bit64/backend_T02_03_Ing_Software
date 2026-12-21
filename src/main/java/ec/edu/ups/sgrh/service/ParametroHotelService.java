package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.ParametroHotelRequest;
import ec.edu.ups.sgrh.response.ParametroHotelResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Parámetros generales del hotel (RF-04). Cada cambio crea una versión nueva con
 * {@code vigenteDesde}; las versiones anteriores no se modifican.
 */
public interface ParametroHotelService {

    ParametroHotelResponse crearVersion(ParametroHotelRequest request, UUID actorId);

    ParametroHotelResponse obtenerVigente();

    List<ParametroHotelResponse> listarHistorial(Pageable pageable);
}
