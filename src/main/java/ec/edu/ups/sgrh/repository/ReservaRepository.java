package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.Reserva;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface ReservaRepository extends JpaRepository<Reserva, UUID> {

    boolean existsByCodigo(String codigo);

    /** Con los parámetros cargados: hacen falta para calcular el IVA. */
    @Query("select r from Reserva r join fetch r.parametro where r.id = :id")
    Optional<Reserva> buscarConParametros(@Param("id") UUID id);

    /** Bloquea la reserva hasta el fin de la transacción, para que sus pagos se registren de uno en uno. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reserva r where r.id = :id")
    Optional<Reserva> buscarConBloqueo(@Param("id") UUID id);

    /** Reservas cuya estadía toca el rango, ambas fechas incluidas; {@code estado} nulo no filtra. */
    @Query(value = """
            select r from Reserva r join fetch r.parametro
            where r.fechaLlegada <= :hasta and r.fechaSalida >= :desde and r.estado = coalesce(:estado, r.estado)
            """, countQuery = """
            select count(r) from Reserva r
            where r.fechaLlegada <= :hasta and r.fechaSalida >= :desde and r.estado = coalesce(:estado, r.estado)
            """)
    Page<Reserva> buscar(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta,
                         @Param("estado") EstadoReserva estado, Pageable pageable);
}
