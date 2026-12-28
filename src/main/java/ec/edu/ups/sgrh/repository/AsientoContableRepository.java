package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.AsientoContable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AsientoContableRepository extends JpaRepository<AsientoContable, UUID> {
}
