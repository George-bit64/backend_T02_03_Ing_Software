package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.FacturaRequest;
import ec.edu.ups.sgrh.response.FacturaResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Facturación electrónica (RF-19, RF-20; RN-06; DA-02).
 */
public interface FacturaService {

    /** Minutos entre un intento de envío y el siguiente (RF-19). */
    int MINUTOS_ENTRE_INTENTOS = 10;

    /**
     * Guarda la factura de una reserva FINALIZADA y después hace el primer envío al SRI. Si el envío
     * falla, la factura queda guardada para los reintentos.
     *
     * @param request nulo equivale a facturar al cliente de la reserva
     */
    FacturaResponse emitir(UUID reservaId, FacturaRequest request, UUID actorId);

    List<FacturaResponse> listar(UUID reservaId, Pageable pageable);

    FacturaResponse obtener(UUID id);

    /** Reinicia los intentos de una factura en ERROR_ENVIO y la envía de nuevo. */
    FacturaResponse reenviar(UUID id, UUID actorId);

    /** Hace un intento con cada factura sin respuesta del SRI a la que ya le toca. */
    void reintentarEnvios();
}
