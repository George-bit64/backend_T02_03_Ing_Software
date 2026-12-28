package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.Cliente;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ClienteRepository extends JpaRepository<Cliente, UUID> {

    boolean existsByIdentificacion(String identificacion);

    boolean existsByIdentificacionAndIdNot(String identificacion, UUID id);

    /**
     * Búsqueda parcial sin distinguir mayúsculas (RF-06); pasar el mismo texto dos veces. Spring Data
     * escapa los comodines % y _ del texto.
     */
    Page<Cliente> findByIdentificacionContainingIgnoreCaseOrNombresRazonSocialContainingIgnoreCase(
            String identificacion, String nombres, Pageable pageable);
}
