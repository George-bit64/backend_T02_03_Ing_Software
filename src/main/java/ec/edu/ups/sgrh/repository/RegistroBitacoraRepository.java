package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.RegistroBitacora;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RegistroBitacoraRepository extends JpaRepository<RegistroBitacora, UUID> {

    List<RegistroBitacora> findByEntidadAndIdEntidadOrderByFechaHoraAsc(String entidad, String idEntidad);
}
