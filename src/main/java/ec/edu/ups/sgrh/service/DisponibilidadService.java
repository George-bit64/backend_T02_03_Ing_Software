package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.response.DisponibilidadResponse;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;

/**
 * Consulta de disponibilidad (RF-10). Solo informa: la garantía contra la sobre-reserva está en
 * {@link ReservaService#crear}.
 */
public interface DisponibilidadService {

    /**
     * Habitaciones que se pueden reservar en esas fechas, incluidas las que no alcanzan por sí
     * solas para todos los huéspedes, porque se pueden combinar. Si ni todas juntas alcanzan, la
     * lista es vacía.
     */
    List<DisponibilidadResponse> consultar(LocalDate llegada, LocalDate salida, int huespedes, Pageable pageable);
}
