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

    ReservaResponse obtener(UUID id);

    /**
     * Lista las reservas cuya estadía toca el rango, ambas fechas incluidas. Los filtros nulos no
     * se aplican; {@code estado} es un EstadoReserva.
     */
    List<ReservaResponse> listar(LocalDate desde, LocalDate hasta, String estado, Pageable pageable);
}
