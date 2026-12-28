package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.response.NotificacionCorreoResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Correos de confirmación de reservas (RF-13, DA-02). Los crea {@link ConfirmacionReservaService}.
 */
public interface NotificacionCorreoService {

    /** Minutos entre un intento de envío y el siguiente: deja margen para los 5 minutos de RF-13. */
    int MINUTOS_ENTRE_INTENTOS = 1;

    List<NotificacionCorreoResponse> listar(UUID reservaId, Pageable pageable);

    /** Vuelve a dejar PENDIENTE, con 0 intentos, una notificación en ERROR. La envía la tarea. */
    NotificacionCorreoResponse reenviar(UUID id, UUID actorId);

    /**
     * Hace un intento con cada notificación PENDIENTE, cada una en su transacción. Descarta las de
     * reservas CANCELADA o NO_SHOW.
     */
    void enviarPendientes();
}
