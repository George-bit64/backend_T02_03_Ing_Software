package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.CheckInRequest;
import ec.edu.ups.sgrh.response.ReservaResponse;

import java.util.UUID;

/**
 * Entrada y salida de los huéspedes (RF-17, RF-18).
 */
public interface EstadiaService {

    /**
     * Registra a los huéspedes de una reserva CONFIRMADA y ocupa las habitaciones. Se admite desde las
     * 00:00 de la fecha de llegada hasta la hora de check-out del día siguiente, inclusive.
     */
    ReservaResponse registrarCheckIn(UUID reservaId, CheckInRequest request, UUID actorId);

    /**
     * Finaliza una reserva EN_CURSO y deja sus habitaciones EN_LIMPIEZA. Con saldo pendiente solo es
     * posible si se autoriza; el permiso para {@code autorizarSaldo} lo verifica quien llama.
     */
    ReservaResponse registrarCheckOut(UUID reservaId, boolean autorizarSaldo, UUID actorId);
}
