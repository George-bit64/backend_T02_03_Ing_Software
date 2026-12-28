package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.NotaCredito;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface NotaCreditoRepository extends JpaRepository<NotaCredito, UUID> {

    boolean existsByFacturaId(UUID facturaId);

    @Query("select n from NotaCredito n join fetch n.factura where n.factura.id = :facturaId")
    Optional<NotaCredito> buscarPorFactura(@Param("facturaId") UUID facturaId);

    /** Bloquea la nota hasta el fin de la transacción. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from NotaCredito n where n.factura.id = :facturaId")
    Optional<NotaCredito> buscarConBloqueo(@Param("facturaId") UUID facturaId);

    /**
     * Toma la nota para enviarla. Vacío si otra petición la está enviando (SKIP LOCKED) o si ya está
     * autorizada (DA-02).
     */
    @Query(value = """
            select * from nota_credito n
            where n.id = :id and n.estado <> 'AUTORIZADA'
            for update skip locked
            """, nativeQuery = true)
    Optional<NotaCredito> tomarParaEnviar(@Param("id") UUID id);
}
