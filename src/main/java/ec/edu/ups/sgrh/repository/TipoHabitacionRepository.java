package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.TipoHabitacion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface TipoHabitacionRepository extends JpaRepository<TipoHabitacion, UUID> {

    boolean existsByNombreIgnoreCase(String nombre);

    boolean existsByNombreIgnoreCaseAndIdNot(String nombre, UUID id);
}
