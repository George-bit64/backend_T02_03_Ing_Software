package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.ReglaContable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ReglaContableRepository extends JpaRepository<ReglaContable, UUID> {

    /** Indica si alguna regla usa la cuenta en el debe o en el haber (pasar el mismo código dos veces). */
    boolean existsByCuentaDebeCodigoOrCuentaHaberCodigo(String codigoDebe, String codigoHaber);
}
