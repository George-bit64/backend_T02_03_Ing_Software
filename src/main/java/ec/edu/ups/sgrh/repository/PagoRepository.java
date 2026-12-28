package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.Pago;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface PagoRepository extends JpaRepository<Pago, UUID> {

    /** Suma de los pagos de una reserva. */
    interface TotalPagado {

        UUID getReservaId();

        BigDecimal getValor();
    }

    Page<Pago> findByReservaId(UUID reservaId, Pageable pageable);

    /** Suma lo pagado en varias reservas con una sola consulta; las que no tienen pagos no aparecen. */
    @Query("""
            select p.reserva.id as reservaId, sum(p.valor) as valor from Pago p
            where p.reserva.id in :reservaIds
            group by p.reserva.id
            """)
    List<TotalPagado> sumarPorReservas(@Param("reservaIds") Collection<UUID> reservaIds);

    /** Suma lo pagado en una reserva; cero si no tiene pagos. */
    @Query("select coalesce(sum(p.valor), 0) from Pago p where p.reserva.id = :reservaId")
    BigDecimal sumarPorReserva(@Param("reservaId") UUID reservaId);
}
