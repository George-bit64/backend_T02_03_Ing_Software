package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.LineaAsiento;
import ec.edu.ups.sgrh.model.LineaAsientoId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LineaAsientoRepository extends JpaRepository<LineaAsiento, LineaAsientoId> {

    /** Indica si la cuenta tiene movimientos (RF-03). */
    boolean existsByCuentaCodigo(String codigo);
}
