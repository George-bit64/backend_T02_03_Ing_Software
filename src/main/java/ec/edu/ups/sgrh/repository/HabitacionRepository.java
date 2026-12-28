package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.EstadoHabitacion;
import ec.edu.ups.sgrh.model.Habitacion;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HabitacionRepository extends JpaRepository<Habitacion, UUID> {

    boolean existsByNumero(String numero);

    boolean existsByNumeroAndIdNot(String numero, UUID id);

    /** Filtros opcionales: un parámetro nulo no filtra. */
    @Query("""
            select h from Habitacion h
            where h.tipo.id = coalesce(:tipoId, h.tipo.id)
              and h.estado = coalesce(:estado, h.estado)
            """)
    Page<Habitacion> buscar(@Param("tipoId") UUID tipoId, @Param("estado") EstadoHabitacion estado,
                            Pageable pageable);

    /** Bloquea la fila hasta el fin de la transacción, para cambiar el estado sin carreras. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from Habitacion h where h.id = :id")
    Optional<Habitacion> buscarConBloqueo(@Param("id") UUID id);

    /**
     * Bloquea las habitaciones hasta el fin de la transacción, siempre en orden de id para que dos
     * reservas que piden las mismas no se interbloqueen (RF-12). No carga el tipo: así solo se
     * bloquean las filas de habitacion.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from Habitacion h where h.id in :ids order by h.id")
    List<Habitacion> bloquearEnOrden(@Param("ids") Collection<UUID> ids);

    /** Habitaciones que no están en mantenimiento ni reservadas en esas fechas (RF-10). */
    @Query("""
            select h from Habitacion h join fetch h.tipo
            where h.estado <> ec.edu.ups.sgrh.model.EstadoHabitacion.MANTENIMIENTO
              and not exists (
                  select 1 from ReservaHabitacion rh
                  where rh.habitacion = h and rh.activa = true
                    and rh.fechaLlegada < :salida and rh.fechaSalida > :llegada)
            order by h.piso, h.numero
            """)
    List<Habitacion> buscarLibres(@Param("llegada") LocalDate llegada, @Param("salida") LocalDate salida);
}
