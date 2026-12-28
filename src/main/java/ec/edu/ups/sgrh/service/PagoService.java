package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.PagoRequest;
import ec.edu.ups.sgrh.response.PagoResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Pagos de una reserva (RF-21). Un pago no se edita ni se elimina.
 */
public interface PagoService {

    /**
     * Registra el pago con su ingreso y su asiento, todo o nada, y confirma la reserva si los pagos
     * alcanzan el anticipo (RN-04). Una PENDIENTE o CONFIRMADA con el plazo de check-in vencido no
     * admite pagos. Se une a la transacción en curso si la hay.
     */
    PagoResponse registrar(UUID reservaId, PagoRequest request, UUID actorId);

    /** Pagos de la reserva, del más antiguo al más reciente. */
    List<PagoResponse> listar(UUID reservaId, Pageable pageable);
}
