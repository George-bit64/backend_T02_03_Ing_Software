package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.EstadoNotificacion;
import ec.edu.ups.sgrh.model.NotificacionCorreo;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificacionCorreoRepository extends JpaRepository<NotificacionCorreo, UUID> {

    /** Notificación por enviar y el número de intentos que tenía al leerla. */
    interface PorEnviar {

        UUID getId();

        int getIntentos();
    }

    Page<NotificacionCorreo> findByReservaId(UUID reservaId, Pageable pageable);

    /** Bloquea la fila hasta el fin de la transacción. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from NotificacionCorreo n where n.id = :id")
    Optional<NotificacionCorreo> buscarConBloqueo(@Param("id") UUID id);

    /** Primero las de menos intentos: las que siguen fallando no retrasan a las nuevas. */
    @Query("""
            select n.id as id, n.intentos as intentos from NotificacionCorreo n
            where n.estado = :estado
            order by n.intentos, n.id
            """)
    List<PorEnviar> buscarPorEnviar(@Param("estado") EstadoNotificacion estado);

    /**
     * Toma la notificación para enviarla. Vacío si otra ejecución la está enviando (SKIP LOCKED) o ya
     * hizo ese intento (DA-02).
     */
    @Query(value = """
            select * from notificacion_correo n
            where n.id = :id and n.intentos = :intentos and n.estado = 'PENDIENTE'
            for update skip locked
            """, nativeQuery = true)
    Optional<NotificacionCorreo> tomarParaEnviar(@Param("id") UUID id, @Param("intentos") int intentos);
}
