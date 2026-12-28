package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.ReservaHabitacion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ReservaHabitacionRepository extends JpaRepository<ReservaHabitacion, UUID> {

    /** Habitaciones de varias reservas en una sola consulta, con su tipo y sus noches. */
    @Query("""
            select rh from ReservaHabitacion rh
            join fetch rh.habitacion h join fetch h.tipo join fetch rh.noches
            where rh.reserva.id in :reservaIds
            """)
    List<ReservaHabitacion> buscarPorReservas(@Param("reservaIds") Collection<UUID> reservaIds);

    /** Indica si alguna habitación ya está reservada en esas fechas; la salida no cuenta como noche. */
    @Query("""
            select count(rh) > 0 from ReservaHabitacion rh
            where rh.habitacion.id in :habitacionIds and rh.activa = true
              and rh.fechaLlegada < :salida and rh.fechaSalida > :llegada
            """)
    boolean existeSuperpuesta(@Param("habitacionIds") Collection<UUID> habitacionIds,
                              @Param("llegada") LocalDate llegada, @Param("salida") LocalDate salida);

    /** Suma de los precios guardados de todas las noches de la reserva, sin IVA. */
    @Query("select coalesce(sum(n.precio), 0) from NocheReserva n where n.reservaHabitacion.reserva.id = :reservaId")
    BigDecimal sumarPrecios(@Param("reservaId") UUID reservaId);

    /** Igual que {@link #existeSuperpuesta}, sin contar la propia reserva, para poder modificarla. */
    @Query("""
            select count(rh) > 0 from ReservaHabitacion rh
            where rh.habitacion.id in :habitacionIds and rh.activa = true and rh.reserva.id <> :reservaId
              and rh.fechaLlegada < :salida and rh.fechaSalida > :llegada
            """)
    boolean existeSuperpuestaEnOtra(@Param("reservaId") UUID reservaId,
                                    @Param("habitacionIds") Collection<UUID> habitacionIds,
                                    @Param("llegada") LocalDate llegada, @Param("salida") LocalDate salida);

    /** Solo los ids, para bloquear las habitaciones antes de leer su estado. */
    @Query("select rh.habitacion.id from ReservaHabitacion rh where rh.reserva.id = :reservaId")
    List<UUID> buscarHabitacionIds(@Param("reservaId") UUID reservaId);
}
