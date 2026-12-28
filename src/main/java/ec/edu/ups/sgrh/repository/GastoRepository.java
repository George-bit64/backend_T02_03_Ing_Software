package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.Gasto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.UUID;

public interface GastoRepository extends JpaRepository<Gasto, UUID> {

    /** Gastos del rango, ambas fechas incluidas. */
    Page<Gasto> findByFechaBetween(LocalDate desde, LocalDate hasta, Pageable pageable);

    /** Misma comparación que el índice uk_gasto_comprobante, que es la garantía. */
    @Query("""
            select count(g) > 0 from Gasto g
            where lower(trim(g.proveedor)) = lower(trim(:proveedor))
              and lower(trim(g.numeroComprobante)) = lower(trim(:numeroComprobante))
            """)
    boolean existeComprobante(@Param("proveedor") String proveedor,
                              @Param("numeroComprobante") String numeroComprobante);
}
