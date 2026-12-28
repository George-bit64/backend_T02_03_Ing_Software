package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.EstadoReserva;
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

    /** Noches ocupadas en una fecha y la suma de sus precios, sin IVA. */
    interface OcupacionDiaria {

        LocalDate getFecha();

        long getNoches();

        BigDecimal getIngreso();
    }

    /**
     * Ocupación por día del rango, ambas fechas incluidas (RF-28); los días sin noches no aparecen. Si
     * ya hubo check-out, solo cuentan las noches anteriores a su fecha en {@code zona}: así una salida
     * anticipada no ocupa las noches restantes.
     */
    @Query("""
            select n.fecha as fecha, count(n.precio) as noches, sum(n.precio) as ingreso
            from NocheReserva n join n.reservaHabitacion rh join rh.reserva r
            where n.fecha between :desde and :hasta and r.estado in :estados
                  and (r.checkOut is null or n.fecha < cast(function('timezone', :zona, r.checkOut) as LocalDate))
            group by n.fecha
            """)
    List<OcupacionDiaria> sumarOcupacion(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta,
                                         @Param("estados") Collection<EstadoReserva> estados,
                                         @Param("zona") String zona);

    /** Número de una habitación de la reserva. */
    interface NumeroAsignado {

        UUID getReservaId();

        String getNumero();
    }

    /** Números de habitación de varias reservas en una sola consulta, en orden. */
    @Query("""
            select rh.reserva.id as reservaId, h.numero as numero
            from ReservaHabitacion rh join rh.habitacion h
            where rh.reserva.id in :reservaIds
            order by h.numero
            """)
    List<NumeroAsignado> buscarNumeros(@Param("reservaIds") Collection<UUID> reservaIds);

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
