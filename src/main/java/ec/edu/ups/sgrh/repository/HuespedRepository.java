package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.Huesped;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface HuespedRepository extends JpaRepository<Huesped, UUID> {

    /** Huéspedes con esos números, en una sola consulta; el tipo se compara después. */
    List<Huesped> findByIdentificacionIn(Collection<String> identificaciones);
}
