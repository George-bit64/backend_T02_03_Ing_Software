package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.LineaAsiento;
import ec.edu.ups.sgrh.model.LineaAsientoId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface LineaAsientoRepository extends JpaRepository<LineaAsiento, LineaAsientoId> {

    /** Fila del libro diario. */
    interface LineaDiario {

        LocalDate getFecha();

        Integer getNumero();

        String getCuentaCodigo();

        String getCuentaNombre();

        String getDetalle();

        BigDecimal getDebe();

        BigDecimal getHaber();
    }

    /** Líneas de los asientos del rango, ambas fechas incluidas, en una sola consulta (RF-26). */
    @Query("""
            select a.fecha as fecha, a.numero as numero, c.codigo as cuentaCodigo, c.nombre as cuentaNombre,
                   a.detalle as detalle, l.debe as debe, l.haber as haber
            from LineaAsiento l join l.asiento a join l.cuenta c
            where a.fecha between :desde and :hasta
            order by a.fecha, a.numero, l.orden
            """)
    List<LineaDiario> buscarLibroDiario(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    /** Indica si la cuenta tiene movimientos (RF-03). */
    boolean existsByCuentaCodigo(String codigo);
}
