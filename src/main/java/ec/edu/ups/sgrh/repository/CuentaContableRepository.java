package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.CuentaContable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CuentaContableRepository extends JpaRepository<CuentaContable, String> {

    /** Cuentas de primer nivel del plan. */
    Page<CuentaContable> findByCuentaPadreIsNull(Pageable pageable);

    /** Subcuentas directas de una cuenta. */
    Page<CuentaContable> findByCuentaPadreCodigo(String codigo, Pageable pageable);

    boolean existsByCuentaPadreCodigo(String codigo);
}
