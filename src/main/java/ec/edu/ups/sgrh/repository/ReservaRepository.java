package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.EstadoFactura;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.Reserva;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReservaRepository extends JpaRepository<Reserva, UUID> {

    /** Reserva de un cliente con el total de su factura en el estado pedido, o cero. */
    interface ReservaFacturada {

        UUID getId();

        String getCodigo();

        LocalDate getFechaLlegada();

        LocalDate getFechaSalida();

        EstadoReserva getEstado();

        BigDecimal getFacturado();
    }

    /** Totales de todas las reservas de un cliente. */
    interface TotalesCliente {

        long getReservas();

        long getEnEstado();

        BigDecimal getFacturado();
    }

    boolean existsByCodigo(String codigo);

    /**
     * Reservas del cliente, de la llegada más reciente a la más antigua (RF-07). Con un estado de factura
     * vigente no se repite ninguna: lo garantiza uk_factura_reserva_vigente.
     */
    @Query("""
            select r.id as id, r.codigo as codigo, r.fechaLlegada as fechaLlegada, r.fechaSalida as fechaSalida,
                   r.estado as estado, coalesce(f.total, 0) as facturado
            from Reserva r left join Factura f on f.reserva = r and f.estado = :facturaEstado
            where r.cliente.id = :clienteId
            order by r.fechaLlegada desc, r.fechaSalida desc, r.id
            """)
    List<ReservaFacturada> buscarHistorial(@Param("clienteId") UUID clienteId,
                                           @Param("facturaEstado") EstadoFactura facturaEstado, Pageable pageable);

    /** Cuántas reservas tiene el cliente, cuántas están en {@code estado} y cuánto suman sus facturas. */
    @Query("""
            select count(r) as reservas, count(case when r.estado = :estado then 1 end) as enEstado,
                   coalesce(sum(f.total), 0) as facturado
            from Reserva r left join Factura f on f.reserva = r and f.estado = :facturaEstado
            where r.cliente.id = :clienteId
            """)
    TotalesCliente sumarHistorial(@Param("clienteId") UUID clienteId, @Param("estado") EstadoReserva estado,
                                  @Param("facturaEstado") EstadoFactura facturaEstado);

    /** Con los parámetros cargados: hacen falta para calcular el IVA. */
    @Query("select r from Reserva r join fetch r.parametro where r.id = :id")
    Optional<Reserva> buscarConParametros(@Param("id") UUID id);

    /** Bloquea la reserva hasta el fin de la transacción, para que sus pagos se registren de uno en uno. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reserva r where r.id = :id")
    Optional<Reserva> buscarConBloqueo(@Param("id") UUID id);

    /**
     * Reservas en ese estado con llegada anterior a {@code dia}, de la más antigua a la más reciente y con
     * los parámetros cargados. No las bloquea.
     */
    @Query("""
            select r from Reserva r join fetch r.parametro
            where r.estado = :estado and r.fechaLlegada < :dia
            order by r.fechaLlegada, r.id
            """)
    List<Reserva> buscarConLlegadaAnterior(@Param("estado") EstadoReserva estado, @Param("dia") LocalDate dia);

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
