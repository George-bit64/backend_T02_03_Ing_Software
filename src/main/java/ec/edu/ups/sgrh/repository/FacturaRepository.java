package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.EstadoFactura;
import ec.edu.ups.sgrh.model.Factura;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FacturaRepository extends JpaRepository<Factura, UUID> {

    /** Factura por enviar y el número de intentos que tenía al leerla. */
    interface PorEnviar {

        UUID getId();

        int getIntentos();
    }

    Page<Factura> findByReservaId(UUID reservaId, Pageable pageable);

    boolean existsByReservaIdAndEstadoNotIn(UUID reservaId, Collection<EstadoFactura> estados);

    /** Bloquea la fila hasta el fin de la transacción. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Factura f where f.id = :id")
    Optional<Factura> buscarConBloqueo(@Param("id") UUID id);

    /**
     * Bloqueo consultivo: otra emisión espera aquí hasta que esta transacción termine. Se libera
     * solo, al confirmar o al deshacer.
     */
    @Query(value = "select 1 from pg_advisory_xact_lock(:clave)", nativeQuery = true)
    int bloquearNumeracion(@Param("clave") long clave);

    /** El secuencial tiene ancho fijo, así que el mayor texto es también el mayor número. */
    @Query("select max(f.numero) from Factura f where f.numero like concat(:serie, '%')")
    Optional<String> buscarUltimoNumero(@Param("serie") String serie);

    /**
     * Facturas a las que ya les toca otro intento: el intento n + 1 toca {@code n * minutos} después
     * de la emisión. Incluye las GENERADA que quedaron sin enviar, por ejemplo por un reinicio.
     */
    @Query(value = """
            select f.id as id, f.intentos_envio as intentos from factura f
            where f.estado in ('GENERADA', 'PENDIENTE_ENVIO')
              and f.fecha_emision + greatest(f.intentos_envio, 1) * cast(:minutos as integer) * interval '1 minute'
                  <= :ahora
            order by f.fecha_emision, f.numero
            """, nativeQuery = true)
    List<PorEnviar> buscarPorEnviar(@Param("ahora") OffsetDateTime ahora, @Param("minutos") int minutos);

    /**
     * Toma la factura para enviarla. Vacío si otra ejecución la está enviando (SKIP LOCKED) o ya
     * hizo ese intento: así un mismo intento nunca se envía dos veces (DA-02).
     */
    @Query(value = """
            select * from factura f
            where f.id = :id and f.intentos_envio = :intentos and f.estado in ('GENERADA', 'PENDIENTE_ENVIO')
            for update skip locked
            """, nativeQuery = true)
    Optional<Factura> tomarParaEnviar(@Param("id") UUID id, @Param("intentos") int intentos);
}
