package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.Cancelacion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CancelacionRepository extends JpaRepository<Cancelacion, UUID> {
}
