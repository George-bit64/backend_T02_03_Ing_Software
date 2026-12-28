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
}
