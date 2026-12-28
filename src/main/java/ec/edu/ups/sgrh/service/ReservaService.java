package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.CancelacionRequest;
import ec.edu.ups.sgrh.request.ReservaActualizarRequest;
import ec.edu.ups.sgrh.request.ReservaRequest;
import ec.edu.ups.sgrh.response.CancelacionResponse;
import ec.edu.ups.sgrh.response.ReservaResponse;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Reservas (RF-11, RF-12). Toda creación queda en la bitácora (RNF-06) a nombre de {@code actorId}.
 */
public interface ReservaService {

    /** Cada cuánto se buscan reservas sin check-in (RF-16). */
    int MINUTOS_ENTRE_REVISIONES_NO_SHOW = 5;

    /**
     * Crea la reserva con los parámetros vigentes y, si se indica, registra su anticipo en la misma
     * transacción. Queda PENDIENTE, o CONFIRMADA si el anticipo alcanza el mínimo (RN-04).
     */
    ReservaResponse crear(ReservaRequest request, UUID actorId);

    /**
     * Cambia fechas, habitaciones y huéspedes de una reserva PENDIENTE o CONFIRMADA y recalcula todas
     * sus noches con las tarifas actuales (RF-14). Conserva sus parámetros.
     */
    ReservaResponse modificar(UUID id, ReservaActualizarRequest request, UUID actorId);

    /**
     * Único paso a CANCELADA: registra la cancelación, calcula la penalidad y libera las
     * habitaciones (RF-15). El permiso para {@code sinPenalidad} lo verifica quien llama.
     */
    CancelacionResponse cancelar(UUID id, CancelacionRequest request, UUID actorId);

    /**
     * Único paso a NO_SHOW (RF-16): marca todas las reservas CONFIRMADA cuyo plazo de check-in ya terminó,
     * sin importar cuándo, y libera sus habitaciones. Cada una va en su transacción, así que una que falle
     * no detiene a las demás. No genera penalidad, devolución ni asiento.
     */
    void marcarNoShow();

    ReservaResponse obtener(UUID id);

    /**
     * Lista las reservas cuya estadía toca el rango, ambas fechas incluidas. Los filtros nulos no
     * se aplican; {@code estado} es un EstadoReserva.
     */
    List<ReservaResponse> listar(LocalDate desde, LocalDate hasta, String estado, Pageable pageable);
}
