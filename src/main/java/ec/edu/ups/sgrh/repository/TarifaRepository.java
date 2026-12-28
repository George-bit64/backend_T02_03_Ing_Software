package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.Tarifa;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface TarifaRepository extends JpaRepository<Tarifa, UUID> {

    /** Filtro opcional: con {@code tipoId} nulo devuelve todas. */
    @Query("select t from Tarifa t where t.tipo.id = coalesce(:tipoId, t.tipo.id)")
    Page<Tarifa> buscar(@Param("tipoId") UUID tipoId, Pageable pageable);

    /** Ids de las tarifas del tipo que comparten al menos un día con el rango; ambas fechas incluidas. */
    @Query("""
            select t.id from Tarifa t
            where t.tipo.id = :tipoId and t.fechaInicio <= :fechaFin and t.fechaFin >= :fechaInicio
            """)
    List<UUID> buscarSuperpuestas(@Param("tipoId") UUID tipoId, @Param("fechaInicio") LocalDate fechaInicio,
                                  @Param("fechaFin") LocalDate fechaFin);

    /** Tarifas de esos tipos que cubren alguna noche de la estadía, en orden de fecha (RN-05). */
    @Query("""
            select t from Tarifa t
            where t.tipo.id in :tipoIds and t.fechaInicio < :salida and t.fechaFin >= :llegada
            order by t.fechaInicio
            """)
    List<Tarifa> buscarParaEstadia(@Param("tipoIds") Collection<UUID> tipoIds,
                                   @Param("llegada") LocalDate llegada, @Param("salida") LocalDate salida);
}
