package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.model.Reserva;

import java.util.UUID;

/**
 * Confirmación de reservas (RN-04, RF-13).
 */
public interface ConfirmacionReservaService {

    /**
     * Único paso a CONFIRMADA: cambia el estado, lo registra en la bitácora y deja PENDIENTE el correo
     * de confirmación. Exige la transacción de quien llama, así que todo se guarda o nada. No llama al
     * servidor de correo: lo hace después la tarea de envío.
     *
     * @param reserva PENDIENTE y ya bloqueada o recién creada en esa transacción
     */
    void confirmar(Reserva reserva, UUID actorId);
}
