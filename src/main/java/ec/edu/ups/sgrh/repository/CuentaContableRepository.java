package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.CuentaContable;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface CuentaContableRepository extends JpaRepository<CuentaContable, String> {

    /** Cuentas de primer nivel del plan. */
    Page<CuentaContable> findByCuentaPadreIsNull(Pageable pageable);

    /** Subcuentas directas de una cuenta. */
    Page<CuentaContable> findByCuentaPadreCodigo(String codigo, Pageable pageable);

    boolean existsByCuentaPadreCodigo(String codigo);

    /**
     * Bloquea las cuentas hasta el fin de la transacción, siempre en orden de código para evitar
     * interbloqueos (A-08). Las que no existen no aparecen. Debe ser la primera lectura de esas cuentas
     * en la transacción: una ya cargada no se vuelve a leer y podría estar desactualizada.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CuentaContable c where c.codigo in :codigos order by c.codigo")
    List<CuentaContable> bloquearEnOrden(@Param("codigos") Collection<String> codigos);

    /**
     * Como {@link #bloquearEnOrden}, pero compartido: impide cambiar las cuentas sin hacer esperar a otros
     * pagos o gastos que usan las mismas.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select c from CuentaContable c where c.codigo in :codigos order by c.codigo")
    List<CuentaContable> bloquearCompartidoEnOrden(@Param("codigos") Collection<String> codigos);
}
