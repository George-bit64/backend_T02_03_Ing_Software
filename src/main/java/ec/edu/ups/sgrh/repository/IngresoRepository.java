package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.Ingreso;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface IngresoRepository extends JpaRepository<Ingreso, UUID> {
}
