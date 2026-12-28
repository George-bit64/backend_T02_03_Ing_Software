package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.Cliente;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface ClienteRepository extends JpaRepository<Cliente, UUID> {

    boolean existsByIdentificacion(String identificacion);

    boolean existsByIdentificacionAndIdNot(String identificacion, UUID id);

    /**
     * Búsqueda parcial sin distinguir mayúsculas (RF-06); en los nombres tampoco distingue tildes.
     * Usa {@code locate} y no {@code like} para que %, _ y \ sean texto normal, sin escaparlos.
     * Escaparlos antes de {@code unaccent} no bastaría: esa función convierte, por ejemplo, el
     * carácter "％" en el comodín %.
     */
    @Query("""
            select c from Cliente c
            where locate(lower(:texto), lower(c.identificacion)) > 0
               or locate(lower(cast(function('unaccent', :texto) as string)),
                         lower(cast(function('unaccent', c.nombresRazonSocial) as string))) > 0
            """)
    Page<Cliente> buscar(@Param("texto") String texto, Pageable pageable);
}
